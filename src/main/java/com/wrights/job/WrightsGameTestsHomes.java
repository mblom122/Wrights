package com.wrights.job;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.crew.JobType;
import com.wrights.drone.Loadout;
import com.wrights.drone.PortMoves;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightLedger;
import com.wrights.entity.DroneEntity;
import com.wrights.item.WrightItem;
import com.wrights.job.WrightsGameTestsDryPort.Check;
import com.wrights.job.WrightsGameTestsDryPort.Work;
import com.wrights.job.WrightsGameTestsDryPort.Yard;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;
import com.wrights.platform.Nbt;
import com.wrights.schematic.SchematicLibrary;

import static com.wrights.job.WrightsGameTestsDryPort.FULL;
import static com.wrights.job.WrightsGameTestsDryPort.finished;

/** A wright that is sent to a job gets the port nearest the work as its home. None is lost over it, and none is there twice. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsHomes {
    private static final int FAR = 0;
    private static final int NEAR = 1;

    private WrightsGameTestsHomes() {
    }

    /** Yards whose ports work together. The second port is nearer the wall than the first. */
    private static List<Yard> yards(GameTestHelper helper, int row, int each) {
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            for (int i = 0; i < each; i++) {
                Yard yard = new Yard(helper.getLevel(), 7300 + yards.size() * 4, 7700 + row * 8, work);
                yard.together = true;
                yards.add(yard);
            }
        }
        return yards;
    }

    private static ItemStack atlas() {
        ItemStack wright = WrightsGameTestsModules.fitted(5);
        WrightItem.writeName(wright, "Atlas");
        return wright;
    }

    /** Which of its ports that wright is in, or -1 when it is not in one and only one. */
    private static int home(Yard yard, UUID wright) {
        int home = -1;
        for (int i = 0; i < yard.ports.size(); i++) {
            BlockPos at = yard.ports.get(i).getBlockPos();
            if (yard.level.isLoaded(at) && yard.level.getBlockEntity(at) instanceof WrightportBlockEntity port && port.swarm().contains(wright)) {
                if (home >= 0) {
                    return -1;
                }
                home = i;
            }
        }
        return home;
    }

    /** Whether that port has paid for nothing. */
    private static boolean untouched(Yard yard, int port) {
        return yard.ports.get(port).energyStored() == Math.min(FULL, yard.ports.get(port).energyCapacity());
    }

    /** Runs the yards, and looks after each tick that every wright lives in one port, with all it has. */
    private static void run(GameTestHelper helper, List<Yard> yards, int ticks, int crew, BiConsumer<Yard, Integer> begin, BiConsumer<Yard, Integer> steps, boolean always, Check check) {
        Map<Yard, String> wrong = new HashMap<>();
        WrightsGameTestsDryPort.run(helper, yards, ticks, crew, begin, (yard, now) -> {
            steps.accept(yard, now);
            for (Swarm.Unit unit : yard.had) {
                int home = unit == null ? 0 : home(yard, unit.id());
                if (always && home < 0) {
                    wrong.putIfAbsent(yard, "at " + now + " " + unit.name() + " is not in one port");
                } else if (unit != null && home >= 0 && !((WrightportBlockEntity) yard.level.getBlockEntity(yard.ports.get(home).getBlockPos())).swarm().unit(unit.id()).equals(unit)) {
                    wrong.putIfAbsent(yard, "at " + now + " " + unit.name() + " has changed");
                }
            }
        }, (yard, i) -> wrong.containsKey(yard) ? wrong.get(yard) : check.of(yard, i));
    }

    private static DroneEntity flyer(Yard yard) {
        for (var hand : yard.job.hands()) {
            if (hand.entityId != null && yard.level.getEntity(hand.entityId) instanceof DroneEntity drone) {
                return drone;
            }
        }
        return null;
    }

    private static String ended(Yard yard, int home) {
        String what = finished(yard, 4);
        return what != null ? what : home(yard, yard.wright(FAR)) != home ? "it lives in port " + home(yard, yard.wright(FAR)) + " and not " + home : null;
    }

    /** It moves in the moment it is sent, leaves over its old port, and the new one pays for all of it. */
    @GameTest(template = "test_empty", batch = "homes1", timeoutTicks = 6000)
    public static void itMovesToThePortNearestTheWork(GameTestHelper helper) {
        Map<Yard, String> first = new HashMap<>();
        run(helper, yards(helper, 0, 2), 2500, 1, (yard, i) -> {
            yard.port(atlas(), FULL);
            yard.port(ItemStack.EMPTY, FULL);
        }, (yard, now) -> {
            DroneEntity drone = flyer(yard);
            if (drone != null && !first.containsKey(yard)) {
                BlockPos from = yard.ports.get(FAR).getBlockPos();
                first.put(yard, home(yard, yard.wright(FAR)) != NEAR ? "its place was not kept for it" : !yard.ports.get(NEAR).getBlockPos().equals(drone.homePort()) ? "it goes home to " + drone.homePort()
                        : Math.abs(drone.getX() - from.getX() - 0.5) > 1 || Math.abs(drone.getZ() - from.getZ() - 0.5) > 1 ? "it left from " + drone.position() : "");
            }
        }, true, (yard, i) -> !first.getOrDefault(yard, "it never left").isEmpty() ? first.getOrDefault(yard, "it never left") : ended(yard, NEAR) != null ? ended(yard, NEAR)
                : !untouched(yard, FAR) ? "its old port paid" : untouched(yard, NEAR) ? "nobody paid" : null);
    }

    private static final String[] KEEPS = {"full", "dry", "blocked", "no chest", "switched off", "stays", "old port blocked first"};

    /** The nearer port cannot take it, or the player said that it stays. It keeps its home, and that port pays. */
    @GameTest(template = "test_empty", batch = "homes2", timeoutTicks = 6000)
    public static void itKeepsItsHomeWhenTheNearerPortCannotTakeIt(GameTestHelper helper) {
        run(helper, yards(helper, 1, KEEPS.length), 2500, 1, (yard, i) -> {
            yard.port(atlas(), FULL);
            yard.port(ItemStack.EMPTY, KEEPS[i % KEEPS.length].equals("dry") ? 0 : FULL);
            var near = yard.ports.get(NEAR);
            BlockPos above = near.getBlockPos().above(2);
            switch (KEEPS[i % KEEPS.length]) {
                case "full" -> {
                    while (near.swarm().room() > 0) {
                        near.setSwarm(near.swarm().addUnit(Loadout.SCOUT, "Resident"));
                    }
                }
                case "blocked" -> yard.level.setBlockAndUpdate(above, Blocks.STONE.defaultBlockState());
                case "no chest" -> near.setSupplyChest(null);
                case "switched off" -> near.setJoins(false);
                case "stays" -> CrewBook.get(yard.level.getServer()).stay(yard.player.getUUID(), yard.wright(FAR), true);
                case "old port blocked first" -> yard.level.setBlockAndUpdate(yard.ports.get(FAR).getBlockPos().above(2), Blocks.STONE.defaultBlockState());
                default -> {
                }
            }
        }, (yard, now) -> {
            if (now == 200) {
                yard.level.setBlockAndUpdate(yard.ports.get(FAR).getBlockPos().above(2), Blocks.AIR.defaultBlockState());
            }
        }, true, (yard, i) -> {
            boolean moves = KEEPS[i % KEEPS.length].equals("old port blocked first");
            String what = ended(yard, moves ? NEAR : FAR);
            return what != null ? KEEPS[i % KEEPS.length] + ": " + what : !moves && untouched(yard, FAR) ? KEEPS[i % KEEPS.length] + ": its home did not pay" : null;
        });
    }

    /** The port it lives in has an ore order that waits. The wright has nothing to do there, so a job by another port gets it. */
    @GameTest(template = "test_empty", batch = "homes8", timeoutTicks = 6000)
    public static void anIdleWrightOfAPortWithAnOreOrderIsBorrowed(GameTestHelper helper) {
        Map<Yard, Integer> asked = new HashMap<>();
        run(helper, yards(helper, 9, 1), 2500, 1, (yard, i) -> {
            yard.port(atlas(), FULL);
            yard.port(ItemStack.EMPTY, FULL);
            var server = yard.level.getServer();
            for (var node : List.of(com.wrights.research.ResearchNode.SURVEY, com.wrights.research.ResearchNode.STANDING_ORDER)) {
                com.wrights.research.ResearchLedger.get(server).finish(yard.player.getUUID(), node);
            }
            var at = net.minecraft.core.GlobalPos.of(yard.level.dimension(), yard.ports.get(FAR).getBlockPos());
            CompoundTag want = new CompoundTag();
            want.putString("kind", "c:ores/coal");
            want.putInt("count", 50);
            var wants = new net.minecraft.nbt.ListTag();
            wants.add(want);
            CompoundTag order = new CompoundTag();
            order.put("port", net.minecraft.core.GlobalPos.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, at).getOrThrow());
            Nbt.putUUID(order, "owner", yard.player.getUUID());
            order.put("wants", wants);
            var orders = new net.minecraft.nbt.ListTag();
            orders.add(order);
            CompoundTag saved = new CompoundTag();
            saved.put("orders", orders);
            com.wrights.ore.OreOrders.get(server).restore(saved, at);
        }, (yard, now) -> {
            var book = com.wrights.ore.OreOrders.get(yard.level.getServer());
            var order = book.at(net.minecraft.core.GlobalPos.of(yard.level.dimension(), yard.ports.get(FAR).getBlockPos()));
            if (order != null && now % 20 == 0 && !yard.job.finished()) {
                book.step(yard.player, order);
                asked.merge(yard, 1, Integer::sum);
            }
        }, true, (yard, i) -> !asked.containsKey(yard) ? "there was no order" : ended(yard, NEAR));
    }

    /** Its own port is empty from the start, or runs out on the way. It gets another home and goes on without going back first. */
    @GameTest(template = "test_empty", batch = "homes3", timeoutTicks = 6000)
    public static void itMovesWhenItsHomeHasNoPower(GameTestHelper helper) {
        int[] blocks = {0, 1, 7};
        run(helper, yards(helper, 2, blocks.length), 2500, 1, (yard, i) -> {
            // Named by which is first in the list: here the wright lives in the nearer one.
            yard.port(ItemStack.EMPTY, FULL);
            yard.port(atlas(), blocks[i % blocks.length]);
        }, (yard, now) -> { }, true, (yard, i) -> {
            String what = finished(yard, 2);
            return what != null ? what : home(yard, yard.wright(NEAR)) != FAR ? "it did not move" : untouched(yard, FAR) ? "nobody paid" : null;
        });
    }

    /** All are without power, and then the other port is charged. The job says so until then. */
    @GameTest(template = "test_empty", batch = "homes4", timeoutTicks = 6000)
    public static void aDryPortWaitsForAnyPortOfTheNetwork(GameTestHelper helper) {
        Map<Yard, String> wrong = new HashMap<>();
        run(helper, yards(helper, 3, 2), 3000, 1, (yard, i) -> {
            yard.port(atlas(), i % 2 == 0 ? 0 : 3);
            yard.port(ItemStack.EMPTY, 0);
        }, (yard, now) -> {
            if (now == 800) {
                if (yard.job.finished() || home(yard, yard.wright(FAR)) != FAR || !yard.allHome()) {
                    wrong.put(yard, "at 800 " + yard.state());
                }
                yard.load(NEAR, FULL);
            }
        }, true, (yard, i) -> wrong.containsKey(yard) ? wrong.get(yard) : ended(yard, NEAR));
    }

    /** Two go at once and the nearer port has one place. One of them gets it. */
    @GameTest(template = "test_empty", batch = "homes5", timeoutTicks = 6000)
    public static void onePlaceForTwo(GameTestHelper helper) {
        run(helper, yards(helper, 4, 2), 2500, 2, (yard, i) -> {
            yard.port(atlas(), FULL);
            yard.port(ItemStack.EMPTY, FULL);
            yard.port(atlas(), FULL);
            // The third is as near as the second one, so its wright stays or takes the place, and nobody waits.
            var near = yard.ports.get(NEAR);
            while (near.swarm().room() > 1) {
                near.setSwarm(near.swarm().addUnit(Loadout.SCOUT, "Resident"));
            }
        }, (yard, now) -> { }, true, (yard, i) -> {
            String what = finished(yard, 4);
            var near = yard.ports.get(NEAR).swarm();
            return what != null ? what : near.room() < 0 || near.units().size() > near.slots() ? "too many live there" : null;
        });
    }

    private static final String[] EVENTS = {"new port broken", "old port broken", "new port switched off", "owner away", "chunk unloaded"};

    /** Something happens a while after it has moved. It is there once, with all it has, and the job gets done. */
    @GameTest(template = "test_empty", batch = "homes6", timeoutTicks = 8000)
    public static void nothingLosesAWrightThatHasMoved(GameTestHelper helper) {
        int[] after = {0, 3, 8};
        Map<Yard, Integer> left = new HashMap<>();
        Map<Yard, Integer> which = new HashMap<>();
        Set<Yard> away = new HashSet<>();
        run(helper, yards(helper, 5, EVENTS.length * after.length), 4000, 1, (yard, i) -> {
            which.put(yard, i % (EVENTS.length * after.length));
            yard.port(atlas(), FULL);
            yard.port(ItemStack.EMPTY, FULL);
        }, (yard, now) -> {
            WrightsGameTestsAssembler.listed(yard.player).put(yard.player.getUUID(), yard.player);
            if (flyer(yard) != null) {
                left.putIfAbsent(yard, now);
            }
            if (!left.containsKey(yard)) {
                return;
            }
            String event = EVENTS[which.get(yard) % EVENTS.length];
            int since = now - left.get(yard) - after[which.get(yard) / EVENTS.length];
            int x = yard.corner.getX() >> 4;
            int z = yard.corner.getZ() >> 4;
            if (since == 0) {
                switch (event) {
                    case "new port broken" -> yard.level.destroyBlock(yard.ports.get(NEAR).getBlockPos(), true);
                    case "old port broken" -> yard.level.destroyBlock(yard.ports.get(FAR).getBlockPos(), true);
                    case "new port switched off" -> yard.ports.get(NEAR).setJoins(false);
                    case "chunk unloaded" -> yard.level.setChunkForced(x, z, false);
                    default -> away.add(yard);
                }
            }
            if (since >= 0 && since < 300 && event.equals("owner away")) {
                WrightsGameTestsAssembler.logout(yard.player);
            }
            if (since == 200 && event.equals("chunk unloaded")) {
                yard.level.setChunkForced(x, z, true);
                yard.level.getChunk(x, z);
                for (int i = 0; i < yard.ports.size(); i++) {
                    yard.ports.set(i, (WrightportBlockEntity) yard.level.getBlockEntity(yard.ports.get(i).getBlockPos()));
                }
            }
        }, false, (yard, i) -> {
            WrightsGameTestsAssembler.logout(yard.player);
            String event = EVENTS[which.get(yard) % EVENTS.length];
            // The port that was broken lies there as an item. No wright may be in it.
            for (ItemEntity item : yard.level.getEntitiesOfClass(ItemEntity.class, yard.area(), item -> item.getItem().is(ModBlocks.WRIGHTPORT.get().asItem()))) {
                if (Swarm.from(item.getItem()).contains(yard.wright(FAR))) {
                    return event + ": the item has the wright too";
                }
                item.discard();
            }
            String what = finished(yard, 6);
            int home = home(yard, yard.wright(FAR));
            boolean port = event.equals("new port broken") ? home == FAR : home == NEAR;
            return what != null ? event + ": " + what : !port ? event + ": it lives in port " + home : null;
        });
    }

    /** A wright is taken out of its new port before the game has saved. Both chunks are on the disk first, so a crash cannot double or lose it. */
    @GameTest(template = "test_empty")
    public static void bothPortsAreSavedBeforeAMovedWrightIsTakenOut(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        BlockPos one = helper.absolutePos(new BlockPos(1, 1, 1));
        // Another test may stand there: this is well above it, and its land stays awake afterwards.
        BlockPos two = one.offset(32, 40, 0);
        boolean awake = level.getForcedChunks().contains(Chunks.key(two));
        level.setChunkForced(two.getX() >> 4, two.getZ() >> 4, true);
        level.getChunk(two);
        List<WrightportBlockEntity> ports = new ArrayList<>();
        for (BlockPos at : List.of(one, two)) {
            level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            var port = (WrightportBlockEntity) level.getBlockEntity(at);
            port.assignOwner(owner, "Builder");
            ports.add(port);
        }
        ports.getFirst().setSwarm(Swarm.EMPTY.addWright(atlas(), null).addUnit(Loadout.SCOUT, "Other"));
        var atlas = ports.getFirst().swarm().units().getFirst();
        helper.assertTrue(PortMoves.move(level, owner, atlas.id(), one, two), "It did not move");
        ports.getLast().setSwarm(Swarm.EMPTY);
        helper.assertTrue(!saved(level, one).contains(atlas.id()) && saved(level, two).contains(atlas.id()), "The disk has it in " + (saved(level, one).contains(atlas.id()) ? "the old port" : "no port"));
        level.removeBlock(two, false);
        level.setChunkForced(two.getX() >> 4, two.getZ() >> 4, awake);
        helper.succeed();
    }

    private static Swarm saved(ServerLevel level, BlockPos port) {
        HolderLookup.Provider registries = level.registryAccess();
        CompoundTag chunk = level.getChunkSource().chunkMap.read(Chunks.at(port)).join().orElseGet(CompoundTag::new);
        for (Tag each : Nbt.getList(chunk, "block_entities", Tag.TAG_COMPOUND)) {
            CompoundTag tag = (CompoundTag) each;
            if (Nbt.getInt(tag, "x") == port.getX() && Nbt.getInt(tag, "y") == port.getY() && Nbt.getInt(tag, "z") == port.getZ()) {
                var read = new WrightportBlockEntity(port, ModBlocks.WRIGHTPORT.get().defaultBlockState());
                Levels.load(read, tag, registries);
                return read.swarm();
            }
        }
        return Swarm.EMPTY;
    }

    /** One port between two is switched off, broken or put back. Only the wright that no longer reaches the job goes home, and the job says why. */
    @GameTest(template = "test_empty", batch = "homes7", timeoutTicks = 6000)
    public static void onlyThoseCutOffStop(GameTestHelper helper) {
        Map<Yard, WrightportBlockEntity[]> chain = new HashMap<>();
        Map<Yard, UUID> far = new HashMap<>();
        Map<Yard, Integer> cut = new HashMap<>();
        Map<Yard, String> wrong = new HashMap<>();
        Map<Yard, Integer> number = new HashMap<>();
        List<Yard> yards = yards(helper, 8, 2);
        run(helper, yards, 3000, 2, (yard, i) -> {
            number.put(yard, i % 2);
            yard.port(atlas(), FULL);
            // The other port in the yard is full, so the one from afar keeps its home.
            var here = yard.ports.getFirst();
            while (here.swarm().room() > 0) {
                here.setSwarm(here.swarm().addUnit(Loadout.SCOUT, "Resident"));
            }
            var between = beside(yard, 5, ItemStack.EMPTY);
            while (between.swarm().room() > 0) {
                between.setSwarm(between.swarm().addUnit(Loadout.SCOUT, "Resident"));
            }
            var end = beside(yard, 10, atlas());
            far.put(yard, end.swarm().units().getFirst().id());
            chain.put(yard, new WrightportBlockEntity[] {between, end});
            // The player wants both, also the one that is so far away that it would not be worth the trip.
            var both = new CrewChoice(CrewChoice.Mode.ONLY, Set.of(yard.wright(FAR), far.get(yard)), Set.of(), false);
            for (JobType type : JobType.values()) {
                CrewBook.get(yard.level.getServer()).choose(yard.player.getUUID(), type, both);
            }
        }, (yard, now) -> {
            int index = yard.job.crewUnits().indexOf(far.get(yard));
            if (!cut.containsKey(yard) && yard.changed() >= 4 && index >= 0) {
                cut.put(yard, now);
                if (number.get(yard) == 0) {
                    chain.get(yard)[0].setJoins(false);
                } else {
                    yard.level.removeBlock(chain.get(yard)[0].getBlockPos(), false);
                }
            } else if (cut.containsKey(yard) && now == cut.get(yard) + 2 && !yard.job.finished()) {
                var note = CrewRoster.note(yard.player, SchematicLibrary.get(yard.level.getServer()), yard.job);
                if (index >= 0 || yard.job.crewUnits().isEmpty() || note == null || !note.getString().startsWith("1 wright went home. Its wrightport at ")) {
                    wrong.put(yard, "it goes on with " + yard.job.crewUnits().size() + " and says " + (note == null ? "nothing" : note.getString()));
                }
            }
        }, true, (yard, i) -> {
            WrightportBlockEntity[] ports = chain.get(yard);
            String what = !cut.containsKey(yard) ? "the one from afar never came" : wrong.containsKey(yard) ? wrong.get(yard) : finished(yard, 4);
            what = what == null && !ports[1].swarm().contains(far.get(yard)) ? "the one that was cut off is gone" : what;
            for (WrightportBlockEntity port : ports) {
                yard.level.removeBlock(port.getBlockPos(), false);
                yard.level.setChunkForced(port.getBlockPos().getX() >> 4, port.getBlockPos().getZ() >> 4, false);
            }
            return what;
        });
    }

    /** Another port of the yard's owner, so many chunks to the south. */
    private static WrightportBlockEntity beside(Yard yard, int chunks, ItemStack wright) {
        BlockPos at = yard.corner.offset(4, 0, 4 + chunks * 16);
        yard.level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
        yard.level.getChunk(at);
        yard.level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) yard.level.getBlockEntity(at);
        port.assignOwner(yard.player.getUUID(), "Boss");
        port.setSwarm(wright.isEmpty() ? Swarm.EMPTY : Swarm.EMPTY.addWright(wright, null));
        port.energyStorage().loadAmount(FULL);
        port.setSupplyChest(at.above(3));
        // Enough that its wright is still building when it is cut off.
        yard.level.setBlockAndUpdate(at.above(3), Blocks.CHEST.defaultBlockState());
        var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) yard.level.getBlockEntity(at.above(3));
        // The world stays from one test run to the next, and with it what was dug into the chest.
        chest.clearContent();
        chest.setItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 64));
        yard.otherChests.put(at.above(3), 64);
        return port;
    }

    /** The list of ports lacks one, as after its file was deleted or in a world from an older version. It is there again when its chunk is loaded. */
    @GameTest(template = "test_empty")
    public static void aPortThatTheListLacksComesBackWithItsChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID owner = UUID.randomUUID();
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(at);
        port.assignOwner(owner, "Builder");
        port.setSwarm(Swarm.EMPTY.addWright(atlas(), null));
        UUID wright = port.swarm().units().getFirst().id();
        var ledger = WrightLedger.get(level.getServer());
        ledger.forget(level.dimension(), at);
        helper.assertTrue(PortMoves.find(level, owner, UUID.randomUUID()) == null && ledger.listed(owner).isEmpty(), "Still in the list");
        ledger.reconcile(level.dimension(), level.getChunkAt(at));
        helper.assertTrue(PortMoves.find(level, owner, wright) != null && ledger.listed(owner).size() == 1, "The port did not come back");
        helper.succeed();
    }
}
