package com.wrights.job;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.AdvancedAssemblerBlockEntity;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.drone.AssemblyTransfers;
import com.wrights.drone.Loadout;
import com.wrights.drone.PartSlot;
import com.wrights.drone.PortalTrip.Stage;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightHomes;
import com.wrights.drone.WrightModules;
import com.wrights.entity.DroneEntity;
import com.wrights.item.WrightItem;
import com.wrights.job.WrightsGameTestsDryPort.Work;
import com.wrights.job.WrightsGameTestsDryPort.Yard;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.ore.SurveyFleet;
import com.wrights.platform.Levels;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;

import static com.wrights.job.WrightsGameTestsDryPort.BLOCKS;
import static com.wrights.job.WrightsGameTestsDryPort.FULL;
import static com.wrights.job.WrightsGameTestsDryPort.finished;
import static com.wrights.job.WrightsGameTestsDryPort.run;

/** With the Apex Wormhole research an Apex leaves a placed port through the portal above it. All wrights leave it only when nothing is in the way there. No wright is lost over it. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsPortal {
    private WrightsGameTestsPortal() {
    }

    private static List<Yard> yards(GameTestHelper helper, int row, int each) {
        List<Yard> yards = new ArrayList<>();
        for (Work work : Work.values()) {
            for (int i = 0; i < each; i++) {
                Yard yard = new Yard(helper.getLevel(), 7300 + yards.size() * 4, 7500 + row * 8, work);
                research(yard.level, yard.player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
                yards.add(yard);
            }
        }
        return yards;
    }

    static void research(ServerLevel level, UUID player, ResearchNode... nodes) {
        for (ResearchNode node : nodes) {
            com.wrights.research.ResearchLedger.get(level.getServer()).finish(player, node);
        }
    }

    private static void block(Yard yard, int port, boolean on) {
        yard.level.setBlockAndUpdate(yard.ports.get(port).getBlockPos().above(2), (on ? Blocks.STONE : Blocks.AIR).defaultBlockState());
    }

    static List<DroneEntity> flyers(Yard yard) {
        return yard.level.getEntitiesOfClass(DroneEntity.class, yard.area().inflate(40), drone -> drone.isAlive()
                && (yard.player.getUUID().equals(drone.ownerId()) || yard.job.hands().stream().anyMatch(hand -> drone.getUUID().equals(hand.entityId))));
    }

    private static String reason(Yard yard) {
        var text = CrewRoster.waitingText(yard.player, SchematicLibrary.get(yard.level.getServer()), yard.job);
        return text != null && text.getContents() instanceof TranslatableContents contents ? contents.getKey() : "nothing";
    }

    /** Each port still has the wright it had, and nobody flies twice. */
    private static String same(Yard yard, Map<Yard, List<UUID>> before) {
        for (int i = 0; i < yard.ports.size(); i++) {
            var there = ((WrightportBlockEntity) yard.level.getBlockEntity(yard.ports.get(i).getBlockPos())).swarm().units().stream().map(Swarm.Unit::id).toList();
            if (!there.equals(List.of(before.get(yard).get(i)))) {
                return "port " + i + " had " + before.get(yard).get(i) + " and has " + there;
            }
        }
        return null;
    }

    static void note(Map<Yard, List<UUID>> before, Yard yard) {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < yard.ports.size(); i++) {
            ids.add(yard.wright(i));
        }
        before.put(yard, ids);
    }

    static String ended(Yard yard, Map<Yard, List<UUID>> before, int flights) {
        String wrong = finished(yard, flights);
        return wrong != null ? wrong : same(yard, before);
    }

    @GameTest(template = "test_empty")
    public static void whatIsInTheWay(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = WrightsGameTestsStorage.player(helper, "Builder");
        BlockPos port = WrightsGameTestsStorage.port(helper, player).getBlockPos();
        helper.assertTrue(WrightHomes.canLaunch(level, port) && WrightHomes.canLaunch(null, port) && WrightHomes.canLaunch(level, null)
                && WrightHomes.canLaunch(level, port.offset(100_000, 0, 0)), "Nothing is in the way");
        for (Block free : List.of(Blocks.SHORT_GRASS, Blocks.TORCH, Blocks.WATER, Blocks.VINE)) {
            level.setBlock(port.above(2), free.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            helper.assertTrue(WrightHomes.canLaunch(level, port), free + " is in the way");
        }
        for (Block shut : List.of(Blocks.STONE, Blocks.GLASS, Blocks.STONE_SLAB, Blocks.WHITE_CARPET)) {
            level.setBlock(port.above(2), shut.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            helper.assertTrue(!WrightHomes.canLaunch(level, port), shut + " is not in the way");
        }
        level.setBlock(port.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(port.above(3), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.assertTrue(WrightHomes.canLaunch(level, port), "A roof over the free block is in the way");
        // A port from before it was two blocks high.
        level.setBlock(port.above(), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.assertTrue(!WrightHomes.canLaunch(level, port), "A block in its upper half is not in the way");
        level.setBlock(port.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.assertTrue(WrightHomes.canLaunch(level, port), "It cannot leave an old port");
        level.setBlock(port.above(3), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.succeed();
    }

    /** One of two is shut in from the start. The other does it all. */
    @GameTest(template = "test_empty", batch = "portal1", timeoutTicks = 6000)
    public static void anotherPortTakesTheJob(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        run(helper, yards(helper, 0, 2), 2500, 2, (yard, i) -> {
            yard.port(5, FULL);
            yard.port(5, FULL);
            block(yard, i % 2, true);
            note(before, yard);
        }, (yard, now) -> { }, (yard, i) -> yard.flown(i % 2) != 0 ? "it left a blocked port" : ended(yard, before, 3));
    }

    /** Two on the job, and one port is shut while its wright is out or at home. The other finishes. */
    @GameTest(template = "test_empty", batch = "portal2", timeoutTicks = 6000)
    public static void aBlockAboveOnePortOnTheWay(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        Set<Yard> shut = new HashSet<>();
        run(helper, yards(helper, 1, 3), 2500, 2, (yard, i) -> {
            yard.port(3, FULL);
            yard.port(3, FULL);
            note(before, yard);
        }, (yard, now) -> {
            if (yard.changed() >= 4 && shut.add(yard)) {
                block(yard, 0, true);
            }
        }, (yard, i) -> !shut.contains(yard) ? "never shut" : ended(yard, before, 4));
    }

    /** All are shut in the middle of the job. It waits, says why, and goes on by itself. */
    @GameTest(template = "test_empty", batch = "portal3", timeoutTicks = 6000)
    public static void aJobWaitsForAFreeBlockAndGoesOn(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, String> wrong = new HashMap<>();
        Set<Yard> shut = new HashSet<>();
        run(helper, yards(helper, 2, 3), 3000, 2, (yard, i) -> {
            yard.port(1, FULL);
            yard.port(1, FULL);
            note(before, yard);
            // One of the three is shut before anybody has left.
            block(yard, 0, i % 3 == 0);
            block(yard, 1, i % 3 == 0);
        }, (yard, now) -> {
            if (now < 1200 && yard.changed() >= 4 && shut.add(yard)) {
                block(yard, 0, true);
                block(yard, 1, true);
                // Those who are out may go on. Called home, they stay there.
                yard.job.hands().forEach(hand -> {
                    if (hand.entityId != null && yard.level.getEntity(hand.entityId) instanceof DroneEntity drone) {
                        drone.flyHome(yard.player, 0, 1, hand.homePort);
                        hand.entityId = null;
                    }
                });
            }
            if (now == 1200) {
                if (yard.job.finished() || !flyers(yard).isEmpty()) {
                    wrong.put(yard, "at 1200 " + yard.state());
                } else if (!reason(yard).equals("message.wrights.crew_why_blocked")) {
                    wrong.put(yard, "it says " + reason(yard) + ", " + yard.state());
                }
                block(yard, 0, false);
                block(yard, 1, false);
            }
        }, (yard, i) -> wrong.containsKey(yard) ? wrong.get(yard) : ended(yard, before, 5));
    }

    /** Put there and taken away again and again. Nobody is lost, nobody is there twice, and it gets done. */
    @GameTest(template = "test_empty", batch = "portal4", timeoutTicks = 6000)
    public static void aBlockThatComesAndGoes(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, String> wrong = new HashMap<>();
        int[] every = {7, 23, 61};
        run(helper, yards(helper, 3, 3), 3000, 2, (yard, i) -> {
            yard.port(3, FULL);
            yard.port(3, 5);
            note(before, yard);
        }, (yard, now) -> {
            int beat = every[Math.floorMod(yard.corner.getX() / 64, 3)];
            if (now < 1200 && now % beat == 0) {
                block(yard, 0, now / beat % 2 == 0);
                block(yard, 1, now / beat % 3 == 0);
            }
            if (now == 1200) {
                block(yard, 0, false);
                block(yard, 1, false);
            }
            Set<UUID> units = new HashSet<>();
            for (var hand : yard.job.hands()) {
                if (hand.entityId != null && !units.add(hand.entityId)) {
                    wrong.put(yard, "two have one flyer");
                }
            }
        }, (yard, i) -> wrong.containsKey(yard) ? wrong.get(yard) : ended(yard, before, 25));
    }

    /** The server stops while a wright is in each part of its way, and starts again. */
    @GameTest(template = "test_empty", batch = "portal5", timeoutTicks = 6000)
    public static void aTripGoesOnAfterARestart(GameTestHelper helper) {
        Stage[] stages = {Stage.WAIT, Stage.RISE, Stage.AWAY, Stage.ARRIVE, Stage.ENTER};
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, Stage> at = new HashMap<>();
        Set<Yard> done = new HashSet<>();
        run(helper, yards(helper, 4, stages.length), 2500, 1, (yard, i) -> {
            yard.port(5, FULL);
            note(before, yard);
            at.put(yard, stages[i % stages.length]);
        }, (yard, now) -> {
            for (DroneEntity drone : flyers(yard)) {
                if (drone.portalStage() == at.get(yard) && done.add(yard)) {
                    CompoundTag saved = new CompoundTag();
                    if (!drone.saveAsPassenger(saved)) {
                        done.remove(yard);
                        return;
                    }
                    drone.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                    var loaded = EntityType.loadEntityRecursive(saved, yard.level, entity -> entity);
                    helper.assertTrue(loaded instanceof DroneEntity same && same.portalStage() == at.get(yard), "The stage was not saved: " + at.get(yard));
                    yard.level.addFreshEntity(loaded);
                }
            }
        }, (yard, i) -> !done.contains(yard) ? "never seen in " + at.get(yard) : ended(yard, before, 3));
    }

    /** The same on its way home, and with a block that was put over its port in the meantime. It is home each time, and never kept out. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void homeAfterARestartAndUnderABlock(GameTestHelper helper) {
        var level = helper.getLevel();
        WrightsGameTestsAway.keepAwake(helper);
        var player = WrightsGameTestsAssembler.login(helper);
        research(level, player.getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
        BlockPos port = WrightsGameTestsAssembler.port(helper, player).getBlockPos();
        Stage[] stages = {Stage.ENTER, Stage.AWAY, Stage.DOWN, null};
        DroneEntity[] flyer = {null};
        int[] at = {0};
        EnumSet<Stage> seen = EnumSet.noneOf(Stage.class);
        boolean[] loaded = {false};
        helper.onEachTick(() -> {
            if (at[0] >= stages.length || !level.isPositionEntityTicking(port)) {
                return;
            }
            if (flyer[0] == null) {
                // The test area has a roof there.
                level.setBlockAndUpdate(port.above(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(port.above(2), (stages[at[0]] == null ? Blocks.STONE : Blocks.AIR).defaultBlockState());
                flyer[0] = new DroneEntity(com.wrights.entity.ModEntities.DRONE.get(), level);
                flyer[0].setParts(new Loadout(5, 5, 5, 5));
                // On the side that lies in the same chunk: the one beside it can be asleep, and there it hangs still.
                flyer[0].setPos(port.getX() + ((port.getX() & 15) < 13 ? 2.5D : -1.5D), port.getY() + 1.0D, port.getZ() + 0.5D);
                level.addFreshEntity(flyer[0]);
                flyer[0].flyHome(player, 0, 1, port);
                return;
            }
            Stage stage = flyer[0].portalStage();
            seen.add(stage);
            if (!loaded[0] && stage == stages[at[0]] && flyer[0].isAlive()) {
                loaded[0] = true;
                CompoundTag saved = new CompoundTag();
                helper.assertTrue(flyer[0].saveAsPassenger(saved), "Not saved");
                flyer[0].remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                flyer[0] = (DroneEntity) EntityType.loadEntityRecursive(saved, level, entity -> entity);
                helper.assertTrue(flyer[0].portalStage() == stage, "The stage was not saved: " + stage);
                level.addFreshEntity(flyer[0]);
            }
            if (flyer[0].isRemoved()) {
                Stage wanted = stages[at[0]];
                helper.assertTrue(wanted == null ? !seen.contains(Stage.DOWN) : loaded[0] && seen.contains(Stage.DOWN), "For " + wanted + " it was seen in " + seen);
                flyer[0] = null;
                loaded[0] = false;
                seen.clear();
                at[0]++;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(at[0] == stages.length, "Not home: " + at[0] + ", " + seen);
            WrightsGameTestsAssembler.logout(player);
        });
    }

    /** Its chunk is unloaded while the wright is out. */
    @GameTest(template = "test_empty", batch = "portal6", timeoutTicks = 6000)
    public static void aChunkThatIsUnloadedKeepsTheWright(GameTestHelper helper) {
        Map<Yard, List<UUID>> before = new HashMap<>();
        Map<Yard, Integer> off = new HashMap<>();
        EnumSet<Stage> seen = EnumSet.noneOf(Stage.class);
        run(helper, yards(helper, 5, 3), 3000, 1, (yard, i) -> {
            yard.port(5, FULL);
            note(before, yard);
        }, (yard, now) -> {
            Stage wanted = List.of(Stage.RISE, Stage.AWAY, Stage.ARRIVE).get(Math.floorMod(yard.corner.getX() / 64, 3));
            int x = yard.corner.getX() >> 4;
            int z = yard.corner.getZ() >> 4;
            if (!off.containsKey(yard) && flyers(yard).stream().anyMatch(drone -> drone.portalStage() == wanted)) {
                off.put(yard, now);
                seen.add(wanted);
                yard.level.setChunkForced(x, z, false);
            }
            if (off.containsKey(yard) && now == off.get(yard) + 200) {
                yard.level.setChunkForced(x, z, true);
                yard.level.getChunk(x, z);
                var fresh = (WrightportBlockEntity) yard.level.getBlockEntity(yard.ports.getFirst().getBlockPos());
                yard.ports.set(0, fresh);
            }
        }, (yard, i) -> !off.containsKey(yard) ? "never unloaded, seen " + seen : ended(yard, before, 4));
    }

    /** Hauling waits too, and begins when the block is gone. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void haulingWaitsForAFreeBlock(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = WrightsGameTestsStorage.player(helper, "Hauler");
        var port = WrightsGameTestsStorage.port(helper, owner);
        port.setSwarm(port.swarm().addUnit());
        port.energyStorage().loadAmount(1000);
        BlockPos above = port.getBlockPos().above(2);
        level.setBlockAndUpdate(above, Blocks.STONE.defaultBlockState());
        var from = WrightsGameTestsStorage.barrel(helper, new BlockPos(2, 1, 0), new ItemStack(Items.COBBLESTONE, 6));
        var to = WrightsGameTestsStorage.barrel(helper, new BlockPos(0, 1, 2));
        helper.assertTrue(StorageNets.tag(owner, level, helper.absolutePos(new BlockPos(2, 1, 0)), ChestRole.DUMP, null).ok()
                && StorageNets.tag(owner, level, helper.absolutePos(new BlockPos(0, 1, 2)), ChestRole.STORAGE, null).ok(), "Not tagged");
        helper.startSequence().thenIdle(200).thenExecute(() -> {
            helper.assertTrue(from.countItem(Items.COBBLESTONE) == 6 && StorageLedger.get(level.getServer()).trips().stream()
                    .noneMatch(trip -> trip.port().pos().equals(port.getBlockPos())), "It left a blocked port");
            level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
        }).thenWaitUntil(() -> helper.assertTrue(to.countItem(Items.COBBLESTONE) == 6 && from.isEmpty() && port.swarm().units().size() == 1, "Not carried yet")).thenSucceed();
    }

    /** A survey says so and waits. */
    @GameTest(template = "test_empty", batch = "portal7", timeoutTicks = 6000)
    public static void aSurveyWaitsForAFreeBlock(GameTestHelper helper) {
        var camp = new WrightsGameTestsSurvey.Camp(helper, 40, 1);
        BlockPos above = camp.at.pos().above(2);
        camp.level.setBlockAndUpdate(above, Blocks.STONE.defaultBlockState());
        SurveyFleet.start(camp.player, camp.port);
        // The land around loads when the computer has time for it, and until then the survey says that instead.
        helper.startSequence().thenIdle(100).thenWaitUntil(() -> camp.check(camp.state() != SurveyFleet.State.NOT_LOADED, "The land is not loaded")).thenExecute(() -> {
            camp.check(camp.mapped() == 0 && (camp.job() == null || camp.state() == SurveyFleet.State.BLOCKED), "It says " + camp.state());
            camp.level.setBlockAndUpdate(above, Blocks.AIR.defaultBlockState());
            if (camp.job() == null) {
                camp.start();
            }
        }).thenWaitUntil(() -> camp.check(camp.job() == null && camp.mapped() == 9, "Not done: " + camp.mapped() + ", " + camp.state())).thenExecute(camp::over).thenSucceed();
    }

    /** The card names what keeps some of them at home, and does not call those charging that cannot leave. */
    @GameTest(template = "test_empty", batch = "portal8", timeoutTicks = 6000)
    public static void theCardTellsWhoCannotLeave(GameTestHelper helper) {
        Map<Yard, Set<String>> said = new HashMap<>();
        Map<Yard, Integer> kinds = new HashMap<>();
        run(helper, yards(helper, 6, 3), 2500, 3, (yard, i) -> {
            kinds.put(yard, i % 3);
            yard.port(1, FULL);
            yard.port(1, i % 3 == 2 ? 1 : FULL);
            yard.port(1, FULL);
        }, (yard, now) -> {
            if (now == 3) {
                block(yard, 0, true);
                if (kinds.get(yard) == 1) {
                    block(yard, 1, true);
                }
                yard.job.hands().stream().filter(hand -> hand.entityId != null && !WrightHomes.canLaunch(yard.level, hand.homePort)).forEach(hand -> {
                    if (yard.level.getEntity(hand.entityId) instanceof DroneEntity drone) {
                        drone.discard();
                    }
                    hand.entityId = null;
                });
            }
            var note = yard.job.finished() ? null : CrewRoster.note(yard.player, SchematicLibrary.get(yard.level.getServer()), yard.job);
            if (note != null) {
                said.computeIfAbsent(yard, key -> new HashSet<>()).add(note.getString());
            }
        }, (yard, i) -> {
            String wanted = i % 3 == 1 ? "2 of 3 wrights can't leave. They need a free block above their port" : "1 of 3 wrights can't leave. It needs a free block above its port";
            Set<String> texts = said.getOrDefault(yard, Set.of());
            boolean dry = texts.stream().anyMatch(text -> text.contains("is charging") || text.contains("are charging"));
            return !texts.contains(wanted) || i % 3 == 2 && !texts.contains("1 of 3 wrights is charging. " + wanted) || i % 3 != 2 && dry ? "it says " + texts : finished(yard, 3);
        });
    }

    static int stones(ItemStack stack) {
        return stack.is(Items.STONE) || stack.is(Items.COBBLESTONE) ? stack.getCount() : 0;
    }

    /** What lies around a chunk. It may have fallen all the way down. */
    static List<ItemEntity> drops(ServerLevel level, BlockPos in) {
        int x = in.getX() & ~15;
        int z = in.getZ() & ~15;
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(x - 8, Levels.bottom(level) - 60, z - 8, x + 24, Levels.top(level), z + 24));
    }

    /** Every wright there is around a yard: in its ports, in a port that was dropped, or dropped itself. */
    static List<Swarm.Unit> all(Yard yard) {
        List<Swarm.Unit> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(yard.corner, yard.corner.offset(15, 0, 15))) {
            if (yard.level.getBlockEntity(pos) instanceof WrightportBlockEntity port) {
                found.addAll(port.swarm().units());
            }
        }
        for (ItemEntity item : drops(yard.level, yard.corner)) {
            ItemStack stack = item.getItem();
            found.addAll(stack.getItem() instanceof WrightItem ? Swarm.EMPTY.addWright(stack, null).units() : Swarm.from(stack).units());
        }
        return found;
    }

    private static final Stage[] BROKEN = {Stage.WAIT, Stage.RISE, Stage.AWAY, Stage.ARRIVE, Stage.ENTER, Stage.DOWN};

    /** Its port is broken in each part of the way. The wright is there once afterwards, with its name and its module, in another port or on the ground. */
    @GameTest(template = "test_empty", batch = "portal9", timeoutTicks = 6000)
    public static void aPortBrokenInEachPartOfTheWay(GameTestHelper helper) {
        Map<Yard, Stage> at = new HashMap<>();
        Set<Yard> broken = new HashSet<>();
        Set<Yard> other = new HashSet<>();
        run(helper, yards(helper, 7, BROKEN.length * 2), 1500, 1, (yard, i) -> {
            yard.port(5, FULL);
            ItemStack wright = WrightsGameTestsModules.fitted(5);
            WrightItem.writeName(wright, "Atlas");
            yard.ports.getFirst().setSwarm(Swarm.EMPTY.addWright(wright, null));
            if (i / BROKEN.length % 2 == 1) {
                yard.port(5, FULL);
                yard.ports.getLast().setSwarm(Swarm.EMPTY);
                other.add(yard);
            }
            at.put(yard, BROKEN[i % BROKEN.length]);
        }, (yard, now) -> {
            // Its owner has to be there, or nobody flies home.
            WrightsGameTestsAssembler.listed(yard.player).put(yard.player.getUUID(), yard.player);
            if (!broken.contains(yard) && flyers(yard).stream().anyMatch(drone -> drone.portalStage() == at.get(yard))) {
                broken.add(yard);
                yard.level.destroyBlock(yard.ports.getFirst().getBlockPos(), true);
            }
        }, (yard, i) -> {
            WrightsGameTestsAssembler.logout(yard.player);
            var there = all(yard);
            int stones = yard.wall() + drops(yard.level, yard.corner).stream().mapToInt(item -> stones(item.getItem())).sum()
                    + yard.chest().countItem(Items.STONE) + yard.chest().countItem(Items.COBBLESTONE) + yard.player.getInventory().countItem(Items.STONE) + yard.player.getInventory().countItem(Items.COBBLESTONE);
            String what = !broken.contains(yard) ? "never seen" : !flyers(yard).isEmpty() ? "still out" : there.size() != 1 ? there.size() + " wrights"
                    : !there.getFirst().name().equals("Atlas") || !WrightModules.of(there.getFirst()).equals(WrightModules.of(WrightsGameTestsModules.fitted(5))) ? "it is now " + there.getFirst()
                    : stones != (yard.work == Work.DIG ? 64 + BLOCKS : 64) ? stones + " stones"
                    : other.contains(yard) && yard.job.finished() && yard.changed() != BLOCKS ? "not done" : null;
            drops(yard.level, yard.corner).forEach(ItemEntity::discard);
            return what == null ? null : at.get(yard) + (other.contains(yard) ? " with another port: " : ": ") + what;
        });
    }

    /** What a hauling wright carries through the portal is there once, also when its port is broken, blocked or unloaded then. */
    @GameTest(template = "test_empty", batch = "portal10", timeoutTicks = 4000)
    public static void theLoadIsKeptInThePortal(GameTestHelper helper) {
        var level = helper.getLevel();
        String[] events = {"broken", "blocked", "unloaded"};
        Stage[] stages = {Stage.RISE, Stage.AWAY, Stage.ARRIVE};
        int count = events.length * stages.length;
        // One owner for each port. Ports of one owner share their chests, and a wright whose chest is not loaded would bring its load to the next port's.
        List<ServerPlayer> owners = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            owners.add(WrightsGameTestsStorage.player(helper, "Hauler" + i));
            research(level, owners.get(i).getUUID(), ResearchNode.WORMHOLE, ResearchNode.APEX_WORMHOLE);
        }
        BlockPos[] ports = new BlockPos[count];
        int[] step = new int[count];
        int[] since = new int[count];
        boolean[] begun = {false};
        for (int i = 0; i < count; i++) {
            ports[i] = new BlockPos((7300 + i * 4) * 16 + 4, 150, 7580 * 16 + 4);
            level.setChunkForced(ports[i].getX() >> 4, ports[i].getZ() >> 4, true);
        }
        helper.onEachTick(() -> {
            if (!begun[0]) {
                WrightsGameTestsLand.awaken(level, () -> java.util.Arrays.stream(ports).allMatch(level::isPositionEntityTicking));
                for (BlockPos port : ports) {
                    if (!level.isPositionEntityTicking(port)) {
                        return;
                    }
                }
                begun[0] = true;
                for (int i = 0; i < count; i++) {
                    BlockPos at = ports[i];
                    ServerPlayer owner = owners.get(i);
                    level.setBlockAndUpdate(at, com.wrights.block.ModBlocks.WRIGHTPORT.get().defaultBlockState());
                    var port = (WrightportBlockEntity) level.getBlockEntity(at);
                    port.assignOwner(owner.getUUID(), "Hauler" + i);
                    port.setSwarm(Swarm.EMPTY.addWright(WrightsGameTestsModules.fitted(5), null));
                    port.energyStorage().loadAmount(10_000);
                    level.setBlockAndUpdate(at.offset(8, 0, 0), Blocks.BARREL.defaultBlockState());
                    level.setBlockAndUpdate(at.offset(0, 0, 8), Blocks.BARREL.defaultBlockState());
                    ((Container) level.getBlockEntity(at.offset(8, 0, 0))).setItem(0, new ItemStack(Items.COBBLESTONE, 6));
                    owner.setPos(at.getX() + 2, at.getY(), at.getZ() + 2);
                    helper.assertTrue(StorageNets.tag(owner, level, at.offset(8, 0, 0), ChestRole.DUMP, null, at).ok()
                            && StorageNets.tag(owner, level, at.offset(0, 0, 8), ChestRole.STORAGE, null, at).ok(), "Not tagged");
                }
            }
            for (int i = 0; i < count; i++) {
                BlockPos at = ports[i];
                since[i]++;
                HaulTrip trip = StorageLedger.get(level.getServer()).trips().stream().filter(one -> one.port().pos().equals(at)).findFirst().orElse(null);
                DroneEntity drone = trip != null && trip.entityId() != null && level.getEntity(trip.entityId()) instanceof DroneEntity flyer && flyer.isAlive() ? flyer : null;
                if (step[i] == 0 && drone != null && trip.carried() == 6) {
                    // As after a restart: it leaves the port again, with what it carries.
                    drone.discard();
                    step[i] = 1;
                } else if (step[i] == 1 && drone != null && trip.carried() == 6 && drone.portalStage() == stages[i / events.length]) {
                    step[i] = 2;
                    since[i] = 0;
                    switch (events[i % events.length]) {
                        case "broken" -> level.destroyBlock(at, true);
                        case "blocked" -> level.setBlockAndUpdate(at.above(2), Blocks.STONE.defaultBlockState());
                        default -> level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
                    }
                } else if (step[i] == 2 && since[i] == 200) {
                    level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, true);
                    step[i] = 3;
                }
            }
        });
        helper.succeedWhen(() -> {
            List<String> wrong = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                BlockPos at = ports[i];
                String name = events[i % events.length] + " in " + stages[i / events.length] + ": ";
                if (step[i] != 3 || !level.isPositionEntityTicking(at)) {
                    wrong.add(name + "at step " + step[i]);
                    continue;
                }
                var area = new AABB(at).inflate(14, 6, 14);
                List<Swarm.Unit> wrights = new ArrayList<>(level.getBlockEntity(at) instanceof WrightportBlockEntity port ? port.swarm().units() : List.of());
                int stones = ((Container) level.getBlockEntity(at.offset(8, 0, 0))).countItem(Items.COBBLESTONE) + ((Container) level.getBlockEntity(at.offset(0, 0, 8))).countItem(Items.COBBLESTONE);
                for (ItemEntity item : drops(level, at)) {
                    stones += stones(item.getItem());
                    wrights.addAll(item.getItem().getItem() instanceof WrightItem ? Swarm.EMPTY.addWright(item.getItem(), null).units() : Swarm.from(item.getItem()).units());
                }
                int carried = StorageLedger.get(level.getServer()).trips().stream().filter(one -> one.port().pos().equals(at)).mapToInt(HaulTrip::carried).sum();
                boolean out = !level.getEntitiesOfClass(DroneEntity.class, area).isEmpty();
                if (wrights.size() != 1 || !WrightModules.of(wrights.getFirst()).equals(WrightModules.of(WrightsGameTestsModules.fitted(5))) || stones != 6 || carried != 0 || out) {
                    wrong.add(name + wrights.size() + " wrights, " + stones + " stones, carried " + carried + ", out " + out);
                }
            }
            helper.assertTrue(wrong.isEmpty(), String.join(" / ", wrong));
            for (int i = 0; i < count; i++) {
                BlockPos at = ports[i];
                for (BlockPos pos : List.of(at.offset(8, 0, 0), at.offset(0, 0, 8))) {
                    StorageNets.untag(owners.get(i), level, pos, true);
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                }
                level.setBlock(at.above(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                drops(level, at).forEach(ItemEntity::discard);
                level.setChunkForced(at.getX() >> 4, at.getZ() >> 4, false);
            }
        });
    }

    /** The Advanced Assembler has its own ring. A solid block right above it changes nothing. */
    @GameTest(template = "test_empty")
    public static void anAssemblerWorksUnderASolidBlock(GameTestHelper helper) {
        WrightsGameTestsAssembler.online(helper, player -> {
            var assembler = WrightsGameTestsAssembler.assembler(helper, player);
            BlockPos over = assembler.getBlockPos().above();
            while (helper.getLevel().getBlockState(over).is(assembler.getBlockState().getBlock())) {
                over = over.above();
            }
            helper.getLevel().setBlockAndUpdate(over, Blocks.STONE.defaultBlockState());
            var port = WrightsGameTestsAssembler.port(helper, player);
            port.setSwarm(Swarm.EMPTY.addUnit(Loadout.SCOUT, "Home").addUnit(Loadout.SCOUT, "Out"));
            var home = WrightsGameTestsAssembler.home(helper, player, port);
            UUID id = port.swarm().units().get(1).id();
            helper.assertTrue(AssemblyTransfers.send(player, home, id) == AssemblyTransfers.Send.SENT && port.swarm().units().size() == 1, "Not sent");
            for (PartSlot part : PartSlot.values()) {
                assembler.stock().setStackInSlot(AdvancedAssemblerBlockEntity.slot(part, 2), new ItemStack(part.item(2), 4));
            }
            for (int i = 0; i < 100; i++) {
                assembler.energy().receiveEnergy(Integer.MAX_VALUE, false);
            }
            boolean ring = false;
            for (int i = 0; i < 5000 && port.swarm().units().size() < 2; i++) {
                WrightsGameTestsAssembler.run(assembler, 1);
                ring |= assembler.ring();
            }
            var back = port.swarm().units().stream().filter(unit -> unit.id().equals(id)).findFirst().orElse(null);
            helper.assertTrue(ring && back != null && back.parts().chassis() == 2 && port.swarm().units().size() == 2, "Through the ring " + ring + ", home " + port.swarm().units());
            helper.assertTrue(helper.getLevel().getBlockState(over).is(Blocks.STONE), "The block above is gone");
        });
    }
}
