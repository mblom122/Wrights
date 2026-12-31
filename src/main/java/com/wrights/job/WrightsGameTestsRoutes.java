package com.wrights.job;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.crew.CrewBook;
import com.wrights.crew.CrewChoice;
import com.wrights.item.ModItems;
import com.wrights.logistics.ChestFilter;
import com.wrights.logistics.ChestFilter.Rule;
import com.wrights.logistics.ChestRole;
import com.wrights.logistics.ChestTag;
import com.wrights.logistics.HaulKind;
import com.wrights.logistics.HaulPlanner;
import com.wrights.logistics.HaulRoute;
import com.wrights.logistics.HaulRoute.Much;
import com.wrights.logistics.HaulRoutes.State;
import com.wrights.logistics.HaulTrip;
import com.wrights.logistics.LogisticsBoard;
import com.wrights.logistics.LogisticsBoard.Saved;
import com.wrights.logistics.PortStorage;
import com.wrights.logistics.RouteBook;
import com.wrights.logistics.StorageIndex;
import com.wrights.logistics.StorageLedger;
import com.wrights.logistics.StorageNets;
import com.wrights.logistics.StorageWaits;
import com.wrights.logistics.WaitReason;
import com.wrights.network.LogisticsPayloads.KindSet;
import com.wrights.network.LogisticsPayloads.RoutesControl;
import com.wrights.network.LogisticsPayloads.View;
import com.wrights.platform.Chunks;
import com.wrights.platform.Levels;

/**
 * The player's own routes between two tagged chests, and the switches for what wrights carry by themselves. Every item
 * is counted in every tick: in the chests, in the air and on the ground there are always as many as at the start.
 */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsRoutes {
    private static final ResourceLocation COBBLE = ResourceLocation.parse("minecraft:cobblestone");
    private static final ResourceLocation DIRT = ResourceLocation.parse("minecraft:dirt");
    private static final ResourceLocation SWORD = ResourceLocation.parse("minecraft:wooden_sword");

    // The port stands at 0, 1, 0.
    private static final BlockPos FIRST = new BlockPos(2, 1, 0);
    private static final BlockPos SECOND = new BlockPos(0, 1, 2);
    private static final BlockPos THIRD = new BlockPos(2, 1, 2);
    /** How long nothing may move before a route counts as done: three looks of the planner. */
    private static final int SETTLED = 60;

    private WrightsGameTestsRoutes() {
    }

    /** A player with a Controller, their port with wrights in it, and what the test looks at in each tick. */
    private record Scene(GameTestHelper helper, ServerPlayer owner, WrightportBlockEntity port, long[] quiet) {
        static Scene of(GameTestHelper helper, String name, int wrights) {
            ServerPlayer owner = WrightsGameTestsStorage.player(helper, name);
            owner.getInventory().add(new ItemStack(ModItems.CONTROLLER.get()));
            WrightportBlockEntity port = WrightsGameTestsStorage.port(helper, owner);
            crew(port, wrights);
            return new Scene(helper, owner, port, new long[] {-1L});
        }

        static void crew(WrightportBlockEntity port, int wrights) {
            for (int i = 0; i < wrights; i++) {
                port.setSwarm(port.swarm().addUnit());
            }
            port.energyStorage().loadAmount(20000);
        }

        GlobalPos at(BlockPos relative) {
            return GlobalPos.of(helper.getLevel().dimension(), helper.absolutePos(relative));
        }

        GlobalPos home() {
            return GlobalPos.of(helper.getLevel().dimension(), port.getBlockPos());
        }

        StorageLedger ledger() {
            return StorageLedger.get(helper.getLevel().getServer());
        }

        Container chest(BlockPos relative, ChestRole role, @Nullable ChestFilter filter, ItemStack... stacks) {
            return chest(owner, port, relative, role, filter, stacks);
        }

        Container chest(ServerPlayer player, WrightportBlockEntity of, BlockPos relative, ChestRole role, @Nullable ChestFilter filter, ItemStack... stacks) {
            Container barrel = WrightsGameTestsStorage.barrel(helper, relative, stacks);
            var outcome = StorageNets.tag(player, helper.getLevel(), helper.absolutePos(relative), role, filter, of.getBlockPos());
            helper.assertTrue(outcome.ok(), "Could not tag " + relative + " as " + role + ": " + outcome.outcome());
            return barrel;
        }

        HaulRoute route(@Nullable BlockPos from, BlockPos to, Much much, int count, Rule... what) {
            return new HaulRoute(new UUID(0L, 0L), owner.getUUID(), "Route", from == null ? null : at(from), at(to), List.of(what), much, count, CrewChoice.EVERYONE, 0, false, home());
        }

        /** Saves the route as the page does it, and gives back what the server made of it. */
        HaulRoute save(HaulRoute route) {
            Set<UUID> before = new HashSet<>(ids());
            Saved saved = LogisticsBoard.save(owner, route);
            helper.assertTrue(saved == Saved.OK, "The route was not saved: " + saved);
            return routes().stream().filter(one -> !before.contains(one.id())).findFirst().orElseGet(() -> ledger().routes().route(owner.getUUID(), route.id()));
        }

        List<HaulRoute> routes() {
            return ledger().routes().routes(owner.getUUID());
        }

        List<UUID> ids() {
            return routes().stream().map(HaulRoute::id).toList();
        }

        void control(HaulRoute route, int action) {
            LogisticsBoard.control(owner, new RoutesControl(List.of(route.id()), action));
        }

        void pause(HaulKind kind, boolean paused) {
            helper.assertTrue(LogisticsBoard.kind(owner, new KindSet(home(), kind, paused, CrewChoice.EVERYONE)), kind + " could not be set");
        }

        List<HaulTrip> trips() {
            return ledger().trips().stream().filter(trip -> trip.port().equals(home())).toList();
        }

        /** Looks again at the chest, as the index does in its round and when a player closes it. */
        void look(BlockPos relative) {
            StorageIndex.look(helper.getLevel().getServer(), ledger(), at(relative));
        }

        int carried(Item item) {
            return trips().stream().flatMap(trip -> trip.cargo().stream()).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
        }

        int lying(Item item) {
            return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2.5D), drop -> drop.isAlive() && drop.getItem().is(item)).stream()
                    .mapToInt(drop -> drop.getItem().getCount()).sum();
        }

        /** In every tick: all of the item is in the chests, in the air or on the ground. */
        void kept(Item item, int all, BlockPos... chests) {
            helper.onEachTick(() -> {
                int there = carried(item) + lying(item);
                for (BlockPos chest : chests) {
                    there += helper.getLevel().getBlockEntity(helper.absolutePos(chest)) instanceof Container container ? container.countItem(item) : 0;
                }
                helper.assertTrue(there == all, "There are " + there + " " + item + ", not " + all);
            });
        }

        State state(HaulRoute route) {
            HaulRoute now = ledger().routes().route(owner.getUUID(), route.id());
            return now == null ? null : LogisticsBoard.look(owner, now).state();
        }

        /** Whether that has been so, with no wright out, for as long as the planner needs to look three times. */
        boolean settled(boolean so) {
            if (!so || !trips().isEmpty()) {
                quiet[0] = -1L;
                return false;
            }
            quiet[0] = quiet[0] < 0L ? helper.getTick() : quiet[0];
            return helper.getTick() - quiet[0] >= SETTLED;
        }

        void done(boolean so, HaulRoute route, State wanted, String seen) {
            helper.assertTrue(settled(so), "Not done and settled yet: " + seen + ", " + trips().size() + " out, told " + state(route));
            helper.assertTrue(state(route) == wanted, "The route is told as " + state(route) + ", not " + wanted + ": " + seen);
        }
    }

    // ------------------------------------------------------------------ how much

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteKeepsANumberWhereItGoesAndNotOneMore(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Keeper", 2);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 40), new ItemStack(Items.DIRT, 9));
        var to = scene.chest(SECOND, ChestRole.SUPPLY, null);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.KEEP, 11, Rule.take(COBBLE)));
        int[] taken = new int[1];
        helper.onEachTick(() -> {
            int there = from.countItem(Items.COBBLESTONE) + to.countItem(Items.COBBLESTONE) + scene.carried(Items.COBBLESTONE) + taken[0];
            helper.assertTrue(there == 40, "There are " + there + " cobblestone, not 40");
            helper.assertTrue(to.countItem(Items.COBBLESTONE) <= 11, "More than 11 were brought: " + to.countItem(Items.COBBLESTONE));
            helper.assertTrue(from.countItem(Items.DIRT) == 9 && to.countItem(Items.DIRT) == 0, "Dirt was moved");
        });
        helper.succeedWhen(() -> {
            if (taken[0] == 0) {
                scene.done(to.countItem(Items.COBBLESTONE) == 11 && from.countItem(Items.COBBLESTONE) == 29, route, State.ENOUGH, to.countItem(Items.COBBLESTONE) + " of 11");
                // The player uses five of them: just those five are brought again.
                taken[0] = to.removeItem(0, 5).getCount();
                scene.quiet()[0] = -1L;
                scene.look(SECOND);
            }
            scene.done(to.countItem(Items.COBBLESTONE) == 11 && from.countItem(Items.COBBLESTONE) == 24, route, State.ENOUGH, to.countItem(Items.COBBLESTONE) + " of 11 after five were used");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteMovesAllOfWhatItNamesAndNothingElse(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Mover", 2);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 33), new ItemStack(Items.DIRT, 9), new ItemStack(Items.OAK_PLANKS, 5), new ItemStack(Items.BIRCH_PLANKS, 6));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 2));
        scene.kept(Items.COBBLESTONE, 35, FIRST, SECOND);
        // An item and a tag: all planks go too.
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE), Rule.takeTag(ResourceLocation.parse("minecraft:planks"))));
        helper.succeedWhen(() -> {
            scene.done(to.countItem(Items.COBBLESTONE) == 35 && to.countItem(Items.OAK_PLANKS) == 5 && to.countItem(Items.BIRCH_PLANKS) == 6, route, State.NOTHING,
                    to.countItem(Items.COBBLESTONE) + " of 35 cobblestone");
            helper.assertTrue(from.countItem(Items.DIRT) == 9 && to.countItem(Items.DIRT) == 0 && from.countItem(Items.COBBLESTONE) == 0
                    && from.countItem(Items.OAK_PLANKS) + from.countItem(Items.BIRCH_PLANKS) == 0, "Something else moved, or something was left");
        });
    }

    /** A barrel has 27 slots, so half is 13. Each sword takes one. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteForAChestThatFillsUpStopsAtHalf(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Halver", 2);
        ItemStack[] swords = IntStream.range(0, 20).mapToObj(i -> new ItemStack(Items.WOODEN_SWORD)).toArray(ItemStack[]::new);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, swords);
        var to = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.WOODEN_SWORD, 20, FIRST, SECOND);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.HALF, 0, Rule.take(SWORD)));
        helper.onEachTick(() -> helper.assertTrue(from.countItem(Items.WOODEN_SWORD) >= 13, "It was emptied past half: " + from.countItem(Items.WOODEN_SWORD)));
        helper.succeedWhen(() -> scene.done(from.countItem(Items.WOODEN_SWORD) == 13 && to.countItem(Items.WOODEN_SWORD) == 7, route, State.NOT_HALF,
                from.countItem(Items.WOODEN_SWORD) + " left"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteLeavesANumberBehind(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Leaver", 2);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 30), new ItemStack(Items.OAK_PLANKS, 10), new ItemStack(Items.BIRCH_PLANKS, 10));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, 30, FIRST, SECOND);
        // Of each line of the route: twelve cobblestone, and twelve planks of any wood.
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.LEAVE, 12, Rule.take(COBBLE), Rule.takeTag(ResourceLocation.parse("minecraft:planks"))));
        helper.onEachTick(() -> helper.assertTrue(from.countItem(Items.COBBLESTONE) >= 12 && from.countItem(Items.OAK_PLANKS) + from.countItem(Items.BIRCH_PLANKS) >= 12,
                "Too few were left: " + from.countItem(Items.COBBLESTONE)));
        helper.succeedWhen(() -> scene.done(from.countItem(Items.COBBLESTONE) == 12 && to.countItem(Items.COBBLESTONE) == 18
                && from.countItem(Items.OAK_PLANKS) + from.countItem(Items.BIRCH_PLANKS) == 12 && to.countItem(Items.OAK_PLANKS) + to.countItem(Items.BIRCH_PLANKS) == 8,
                route, State.LEFT, from.countItem(Items.COBBLESTONE) + " cobblestone left"));
    }

    // ------------------------------------------------------------------ what stops one

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteStopsWhenItsChestIsFullAndSaysSo(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Filler", 2);
        ItemStack[] nearlyFull = IntStream.range(0, 27).mapToObj(i -> i < 26 ? new ItemStack(Items.DIRT, 64) : new ItemStack(Items.COBBLESTONE, 55)).toArray(ItemStack[]::new);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 30));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null, nearlyFull);
        scene.kept(Items.COBBLESTONE, 85, FIRST, SECOND);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        helper.succeedWhen(() -> scene.done(to.countItem(Items.COBBLESTONE) == 64 && from.countItem(Items.COBBLESTONE) == 21, route, State.FULL, to.countItem(Items.COBBLESTONE) + " of 64"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteWithNothingToCarrySaysWhatItLacksAndStartsWhenItComes(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Waiter", 1);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.DIRT, 9));
        // Its own filter still counts: it takes no dirt.
        var to = scene.chest(SECOND, ChestRole.STORAGE, ChestFilter.pick(List.of(COBBLE), List.of()));
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.KEEP, 20, Rule.take(COBBLE)));
        HaulRoute dirt = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(DIRT)));
        boolean[] came = new boolean[1];
        helper.succeedWhen(() -> {
            if (!came[0]) {
                scene.done(true, route, State.NOTHING, "nothing there");
                helper.assertTrue(LogisticsBoard.look(scene.owner(), route).item() == Items.COBBLESTONE, "The missing item is not named");
                helper.assertTrue(scene.state(dirt) == State.REFUSES, "Dirt for a chest that takes none is told as " + scene.state(dirt));
                from.setItem(5, new ItemStack(Items.COBBLESTONE, 13));
                scene.look(FIRST);
                came[0] = true;
            }
            scene.done(to.countItem(Items.COBBLESTONE) == 13 && from.countItem(Items.COBBLESTONE) == 0, route, State.NOTHING, to.countItem(Items.COBBLESTONE) + " of 13");
            helper.assertTrue(from.countItem(Items.DIRT) == 9 && to.countItem(Items.DIRT) == 0, "Dirt went to a chest that takes none");
        });
    }

    /** The chest a wright is on its way to fetch from is broken: what lay in it lies on the ground, and the wright comes home. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteWhoseFirstChestIsBrokenMidTripLosesNothing(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Smasher", 1);
        scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 6));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, 6, FIRST, SECOND);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        boolean[] broken = new boolean[1];
        helper.onEachTick(() -> {
            if (!broken[0] && scene.trips().stream().anyMatch(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE && route.id().equals(trip.route()))) {
                broken[0] = true;
                helper.getLevel().destroyBlock(helper.absolutePos(FIRST), true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(broken[0], "No wright was on its way to fetch");
            scene.done(scene.lying(Items.COBBLESTONE) == 6 && to.isEmpty(), route, State.FROM_GONE, scene.lying(Items.COBBLESTONE) + " on the ground");
        });
    }

    /** The chest it brings to is broken while the wright carries: the items go back to where they came from. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteWhoseLastChestIsBrokenMidTripBringsItBack(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Crusher", 1);
        var from = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.COBBLESTONE, 6));
        scene.chest(SECOND, ChestRole.STORAGE, null);
        // It would take the cobblestone, but nobody asked for it to go there.
        var other = scene.chest(THIRD, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, 6, FIRST, SECOND, THIRD);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        boolean[] broken = new boolean[1];
        helper.onEachTick(() -> {
            if (!broken[0] && scene.carried(Items.COBBLESTONE) > 0) {
                broken[0] = true;
                helper.getLevel().destroyBlock(helper.absolutePos(SECOND), true);
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(broken[0], "No wright carried anything");
            scene.done(from.countItem(Items.COBBLESTONE) == 6 && other.isEmpty(), route, State.TO_GONE, from.countItem(Items.COBBLESTONE) + " back");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aRouteToAChestThatIsNotLoadedWaitsAndSaysSo(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Farer", 1);
        var level = helper.getLevel();
        var near = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 6));
        var ledger = scene.ledger();
        var far = GlobalPos.of(level.dimension(), scene.port().getBlockPos().offset(4096, 0, 5120));
        ledger.put(new ChestTag(far, null, scene.owner().getUUID(), scene.home(), ChestRole.STORAGE, ChestFilter.any(), 0, "", false));
        HaulRoute there = scene.save(new HaulRoute(new UUID(0, 0), scene.owner().getUUID(), "There", scene.at(FIRST), far, List.of(), Much.ALL, 0, CrewChoice.EVERYONE, 0, false, scene.home()));
        HaulRoute back = scene.save(new HaulRoute(new UUID(0, 0), scene.owner().getUUID(), "Back", far, scene.at(FIRST), List.of(Rule.take(DIRT)), Much.ALL, 0, CrewChoice.EVERYONE, 0, false, scene.home()));
        ChunkPos land = Chunks.at(far.pos());
        helper.onEachTick(() -> {
            helper.assertTrue(scene.trips().isEmpty(), "A wright was sent toward a chunk that is not loaded");
            helper.assertTrue(!level.getChunkSource().hasChunk(Chunks.x(land), Chunks.z(land)), "The chunk was loaded");
        });
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(near.countItem(Items.COBBLESTONE) == 6, "Items left the chest");
            helper.assertTrue(scene.state(there) == State.TO_AWAY && scene.state(back) == State.FROM_AWAY, "Told " + scene.state(there) + " and " + scene.state(back));
            ledger.remove(far);
            helper.succeed();
        });
    }

    // ------------------------------------------------------------------ pause, delete, save

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aPausedRouteFinishesTheLoadInTheAirAndStartsNoOther(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Pauser", 1);
        int load = com.wrights.WrightsConfig.haulCarry(com.wrights.drone.WrightTier.SCOUT);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, load * 3));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, load * 3, FIRST, SECOND);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0));
        int[] step = new int[1];
        helper.onEachTick(() -> {
            if (step[0] == 0 && scene.carried(Items.COBBLESTONE) > 0) {
                scene.control(route, RoutesControl.PAUSE);
                step[0] = 1;
            } else if (step[0] == 2 && scene.trips().stream().anyMatch(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE)) {
                // One that has not picked anything up yet comes home with nothing.
                scene.control(route, RoutesControl.PAUSE);
                step[0] = 3;
            }
        });
        helper.succeedWhen(() -> {
            if (step[0] <= 1) {
                scene.done(step[0] == 1 && to.countItem(Items.COBBLESTONE) == load && from.countItem(Items.COBBLESTONE) == load * 2, route, State.PAUSED, to.countItem(Items.COBBLESTONE) + " there");
                scene.quiet()[0] = -1L;
                scene.control(route, RoutesControl.RESUME);
                step[0] = 2;
            }
            if (step[0] <= 3) {
                scene.done(step[0] == 3 && to.countItem(Items.COBBLESTONE) == load, route, State.PAUSED, to.countItem(Items.COBBLESTONE) + " there after the second pause");
                scene.quiet()[0] = -1L;
                scene.control(route, RoutesControl.RESUME);
                step[0] = 4;
            }
            scene.done(to.countItem(Items.COBBLESTONE) == load * 3 && from.isEmpty(), route, State.NOTHING, to.countItem(Items.COBBLESTONE) + " there at the end");
        });
    }

    /** A route taken away while its wright carries: the load comes to one of the two chests, and nothing is left over. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aDeletedRouteLosesNothing(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Deleter", 1);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20));
        var to = scene.chest(SECOND, ChestRole.DUMP, null);
        scene.pause(HaulKind.DUMP, true);
        scene.kept(Items.COBBLESTONE, 20, FIRST, SECOND);
        // Dump chests are not emptied now, so a route may fill one.
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0));
        boolean[] gone = new boolean[1];
        helper.onEachTick(() -> {
            if (!gone[0] && scene.carried(Items.COBBLESTONE) > 0) {
                scene.control(route, RoutesControl.DELETE);
                gone[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(scene.settled(gone[0] && from.countItem(Items.COBBLESTONE) + to.countItem(Items.COBBLESTONE) == 20), "Not settled yet");
            helper.assertTrue(scene.routes().isEmpty() && to.countItem(Items.COBBLESTONE) == 0, "The route is still there or its load was still brought: " + to.countItem(Items.COBBLESTONE));
        });
    }

    @GameTest(batch = "stop_and_start_routes", template = "test_empty", timeoutTicks = 2400)
    public static void routesAndTheirLoadsAreSavedWithTheWorld(GameTestHelper helper) {
        Scene first = Scene.of(helper, "Saver", 1);
        first.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 30));
        first.chest(SECOND, ChestRole.STORAGE, null);
        UUID wright = first.port().swarm().units().getFirst().id();
        HaulRoute asked = new HaulRoute(new UUID(0, 0), first.owner().getUUID(), "Stone home", first.at(FIRST), first.at(SECOND), List.of(Rule.take(COBBLE), Rule.takeTag(ResourceLocation.parse("minecraft:planks"))),
                Much.KEEP, 21, new CrewChoice(CrewChoice.Mode.ONLY, Set.of(wright), Set.of(), false), 1, false, first.home());
        HaulRoute route = first.save(asked);
        first.pause(HaulKind.REQUEST, true);
        Scene[] scene = {first};
        int[] stops = new int[1];
        helper.onEachTick(() -> {
            Container from = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(FIRST));
            Container to = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(SECOND));
            int all = from.countItem(Items.COBBLESTONE) + to.countItem(Items.COBBLESTONE) + scene[0].carried(Items.COBBLESTONE);
            helper.assertTrue(all == 30, "There are " + all + " cobblestone, not 30, after " + stops[0] + " stops");
            if (stops[0] < 2 && scene[0].carried(Items.COBBLESTONE) > 0 && to.countItem(Items.COBBLESTONE) >= stops[0] * 8) {
                scene[0] = new Scene(helper, first.owner(), WrightsGameTestsMachines.restart(helper, scene[0].port(), FIRST, SECOND), new long[] {-1L});
                stops[0]++;
                HaulRoute read = scene[0].ledger().routes().route(first.owner().getUUID(), route.id());
                helper.assertTrue(route.equals(read), "The route changed in saving: " + read + ", was " + route);
                helper.assertTrue(scene[0].trips().stream().anyMatch(trip -> route.id().equals(trip.route())), "The load in the air no longer knows its route");
                helper.assertTrue(scene[0].ledger().routes().paused(helper.getLevel().getServer(), first.home(), HaulKind.REQUEST)
                        && !scene[0].ledger().routes().paused(helper.getLevel().getServer(), first.home(), HaulKind.DUMP), "The switches changed in saving");
            }
        });
        helper.succeedWhen(() -> {
            Container to = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(SECOND));
            scene[0].done(stops[0] == 2 && to.countItem(Items.COBBLESTONE) == 21, route, State.ENOUGH, to.countItem(Items.COBBLESTONE) + " of 21 after " + stops[0] + " stops");
        });
    }

    // ------------------------------------------------------------------ circles and order

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoRoutesThatPointAtEachOtherDoNotCarryInACircle(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Circler", 2);
        var a = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20), new ItemStack(Items.DIRT, 4));
        var b = scene.chest(SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 3));
        scene.kept(Items.COBBLESTONE, 23, FIRST, SECOND);
        HaulRoute there = scene.save(new HaulRoute(new UUID(0, 0), scene.owner().getUUID(), "There", scene.at(FIRST), scene.at(SECOND), List.of(Rule.take(COBBLE)), Much.ALL, 0, CrewChoice.EVERYONE, 0, false, scene.home()));
        HaulRoute back = scene.save(scene.route(SECOND, FIRST, Much.ALL, 0));
        int[] most = new int[1];
        boolean[] turned = new boolean[1];
        helper.onEachTick(() -> {
            if (!turned[0]) {
                helper.assertTrue(b.countItem(Items.COBBLESTONE) >= most[0], "Cobblestone was carried back");
                most[0] = b.countItem(Items.COBBLESTONE);
            }
        });
        helper.succeedWhen(() -> {
            if (!turned[0]) {
                scene.done(b.countItem(Items.COBBLESTONE) == 23 && a.countItem(Items.COBBLESTONE) == 0, back, State.CIRCLE, b.countItem(Items.COBBLESTONE) + " of 23");
                helper.assertTrue("There".equals(LogisticsBoard.look(scene.owner(), back).other()), "The other route is not named");
                // The other one is paused: now this one may carry it all back.
                scene.control(there, RoutesControl.PAUSE);
                scene.quiet()[0] = -1L;
                turned[0] = true;
            }
            scene.done(a.countItem(Items.COBBLESTONE) == 23 && b.isEmpty() && a.countItem(Items.DIRT) == 4, back, State.NOTHING, a.countItem(Items.COBBLESTONE) + " back");
        });
    }

    /** From any Storage into a Dump chest that is emptied into Storage: that would never end. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aRouteIntoADumpChestThatIsEmptiedAgainCarriesNothing(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Looper", 2);
        var store = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20));
        var dump = scene.chest(SECOND, ChestRole.DUMP, null);
        HaulRoute one = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0));
        HaulRoute any = scene.save(scene.route(null, SECOND, Much.KEEP, 5, Rule.take(COBBLE)));
        helper.onEachTick(() -> helper.assertTrue(scene.trips().isEmpty() && dump.isEmpty() && store.countItem(Items.COBBLESTONE) == 20, "It was carried in a circle"));
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(scene.state(one) == State.CIRCLE_DUMP && scene.state(any) == State.CIRCLE_DUMP, "Told " + scene.state(one) + " and " + scene.state(any));
            helper.succeed();
        });
    }

    /** From any Storage: the highest priority first, wherever it stands. A Request chest is filled before any route is flown. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteFromAnyStorageTakesFromTheHighestPriorityFirst(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Chooser", 1);
        BlockPos fourth = new BlockPos(1, 1, 2);
        var low = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20));
        var high = scene.chest(THIRD, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 10));
        var to = scene.chest(SECOND, ChestRole.SUPPLY, null);
        var request = scene.chest(fourth, ChestRole.REQUEST, ChestFilter.request(Map.of(DIRT, 4)));
        low.setItem(3, new ItemStack(Items.DIRT, 4));
        scene.look(FIRST);
        helper.assertTrue(StorageNets.setPriority(scene.owner(), helper.getLevel(), helper.absolutePos(THIRD), 5, false).ok(), "The priority could not be set");
        scene.kept(Items.COBBLESTONE, 30, FIRST, SECOND, THIRD, fourth);
        HaulRoute route = scene.save(scene.route(null, SECOND, Much.KEEP, 15, Rule.take(COBBLE)));
        helper.onEachTick(() -> {
            helper.assertTrue(low.countItem(Items.COBBLESTONE) == 20 || high.countItem(Items.COBBLESTONE) == 0, "The chest with the lower priority was used first");
            helper.assertTrue(to.isEmpty() || request.countItem(Items.DIRT) == 4, "The route went before the Request chest");
        });
        helper.succeedWhen(() -> scene.done(to.countItem(Items.COBBLESTONE) == 15 && high.countItem(Items.COBBLESTONE) == 0 && low.countItem(Items.COBBLESTONE) == 15 && request.countItem(Items.DIRT) == 4,
                route, State.ENOUGH, to.countItem(Items.COBBLESTONE) + " of 15"));
    }

    /** A Request chest gives only what it does not ask for itself, and takes no more than it asks for. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteNeverTakesWhatARequestChestKeepsNorFillsOnePastItsNumber(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Asker", 2);
        var first = scene.chest(FIRST, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 9)), new ItemStack(Items.COBBLESTONE, 30));
        var second = scene.chest(SECOND, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 7)));
        scene.kept(Items.COBBLESTONE, 30, FIRST, SECOND);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        helper.succeedWhen(() -> scene.done(second.countItem(Items.COBBLESTONE) == 7 && first.countItem(Items.COBBLESTONE) == 23, route, State.ENOUGH, second.countItem(Items.COBBLESTONE) + " of 7"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 200)
    public static void theOrderIsTheOneThePlayerSetsAndThirtyTwoIsTheMost(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Lister", 0);
        scene.chest(FIRST, ChestRole.STORAGE, null);
        scene.chest(SECOND, ChestRole.STORAGE, null);
        List<HaulRoute> made = new ArrayList<>();
        for (int i = 0; i < RouteBook.MOST; i++) {
            made.add(scene.save(scene.route(FIRST, SECOND, Much.KEEP, i + 1, Rule.take(COBBLE))));
        }
        Saved more = LogisticsBoard.save(scene.owner(), scene.route(FIRST, SECOND, Much.ALL, 0));
        helper.assertTrue(more == Saved.TOO_MANY && scene.routes().size() == RouteBook.MOST, "One more than the most: " + more);
        List<UUID> order = new ArrayList<>(made.stream().map(HaulRoute::id).toList());
        helper.assertTrue(order.equals(scene.ids()), "They are not in the order they were made");
        scene.control(made.get(3), RoutesControl.UP);
        order.add(2, order.remove(3));
        helper.assertTrue(order.equals(scene.ids()), "One step up went wrong");
        scene.control(made.get(3), RoutesControl.DOWN);
        order.add(3, order.remove(2));
        helper.assertTrue(order.equals(scene.ids()), "One step down went wrong");
        scene.control(made.getFirst(), RoutesControl.UP);
        scene.control(made.getLast(), RoutesControl.DOWN);
        helper.assertTrue(order.equals(scene.ids()), "The first went up or the last went down");
        // A changed one keeps its place, also when there are as many as there may be.
        HaulRoute old = made.get(5);
        scene.save(new HaulRoute(old.id(), old.owner(), "New name", old.from(), old.to(), old.what(), Much.ALL, 0, old.who(), 2, true, old.home()));
        HaulRoute now = scene.routes().get(5);
        helper.assertTrue(order.equals(scene.ids()) && now.name().equals("New name") && now.much() == Much.ALL && now.most() == 2 && now.paused(), "The change was not saved in its place: " + now);
        helper.succeed();
    }

    // ------------------------------------------------------------------ who

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aRouteIsFlownByThoseChosenAndNeverByMoreThanItsMost(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Picker", 3);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 40));
        var to = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, 40, FIRST, SECOND);
        UUID second = scene.port().swarm().units().get(1).id();
        UUID third = scene.port().swarm().units().get(2).id();
        HaulRoute asked = scene.route(FIRST, SECOND, Much.ALL, 0);
        HaulRoute route = scene.save(new HaulRoute(asked.id(), asked.owner(), "Two may", asked.from(), asked.to(), asked.what(), asked.much(), 0,
                new CrewChoice(CrewChoice.Mode.ONLY, Set.of(second, third), Set.of(), false), 1, false, asked.home()));
        helper.onEachTick(() -> {
            helper.assertTrue(scene.trips().stream().allMatch(trip -> trip.unit().equals(second) || trip.unit().equals(third)), "One that was not chosen carries");
            long out = scene.trips().stream().filter(trip -> trip.phase() == HaulTrip.Phase.TO_SOURCE || !trip.cargo().isEmpty()).count();
            helper.assertTrue(out <= 1, out + " wrights fly a route that one may fly");
        });
        helper.succeedWhen(() -> scene.done(to.countItem(Items.COBBLESTONE) == 40 && from.isEmpty(), route, State.NOTHING, to.countItem(Items.COBBLESTONE) + " of 40"));
    }

    /** The chests belong to a port without wrights. One of the other port that stays there does not come; when it no longer stays, it does. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aWrightThatStaysInItsPortCarriesOnlyForThatPortsChests(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Stayer", 0);
        var level = helper.getLevel();
        level.setBlockAndUpdate(helper.absolutePos(THIRD), ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var other = (WrightportBlockEntity) level.getBlockEntity(helper.absolutePos(THIRD));
        other.assignOwner(scene.owner().getUUID(), "Stayer");
        Scene.crew(other, 1);
        UUID wright = other.swarm().units().getFirst().id();
        CrewBook book = CrewBook.get(level.getServer());
        book.stay(scene.owner().getUUID(), wright, true);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 12));
        var to = scene.chest(SECOND, ChestRole.SUPPLY, null);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0));
        boolean[] free = new boolean[1];
        helper.onEachTick(() -> helper.assertTrue(free[0] || from.countItem(Items.COBBLESTONE) == 12, "The wright that stays in its port carried for another port's chests"));
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(scene.state(route) == State.NOT_ALLOWED, "Told " + scene.state(route));
            book.stay(scene.owner().getUUID(), wright, false);
            free[0] = true;
        });
        helper.succeedWhen(() -> helper.assertTrue(free[0] && to.countItem(Items.COBBLESTONE) == 12 && from.isEmpty(), to.countItem(Items.COBBLESTONE) + " of 12, told " + scene.state(route)));
    }

    /** Two players side by side: each one's route is flown by their own wrights, and neither can use or change what is the other's. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void twoPlayersRoutesDoNotTouchEachOther(GameTestHelper helper) {
        Scene hers = Scene.of(helper, "Anna", 1);
        var level = helper.getLevel();
        ServerPlayer other = WrightsGameTestsStorage.player(helper, "Bo");
        other.getInventory().add(new ItemStack(ModItems.CONTROLLER.get()));
        level.setBlockAndUpdate(helper.absolutePos(THIRD), ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var port = (WrightportBlockEntity) level.getBlockEntity(helper.absolutePos(THIRD));
        port.assignOwner(other.getUUID(), "Bo");
        Scene.crew(port, 1);
        Scene his = new Scene(helper, other, port, new long[] {-1L});
        BlockPos hisTo = new BlockPos(1, 1, 2);
        BlockPos hisFrom = new BlockPos(2, 1, 1);
        var herFrom = hers.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 12));
        var herTo = hers.chest(SECOND, ChestRole.STORAGE, null);
        var from = his.chest(hisFrom, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 13));
        var to = his.chest(hisTo, ChestRole.STORAGE, null);
        HaulRoute herRoute = hers.save(hers.route(FIRST, SECOND, Much.ALL, 0));
        HaulRoute hisRoute = his.save(his.route(hisFrom, hisTo, Much.ALL, 0));
        // Neither end may be another player's, and nobody pauses, moves, deletes or rewrites another's route.
        for (HaulRoute wrong : List.of(his.route(FIRST, hisTo, Much.ALL, 0), his.route(hisFrom, SECOND, Much.ALL, 0))) {
            Saved saved = LogisticsBoard.save(other, wrong);
            helper.assertTrue(saved != Saved.OK, "A route with another player's chest was saved: " + saved);
        }
        for (int action : new int[] {RoutesControl.PAUSE, RoutesControl.DELETE, RoutesControl.UP}) {
            LogisticsBoard.control(other, new RoutesControl(List.of(herRoute.id()), action));
        }
        LogisticsBoard.save(other, new HaulRoute(herRoute.id(), hers.owner().getUUID(), "Stolen", his.at(hisFrom), his.at(hisTo), List.of(Rule.take(DIRT)), Much.ALL, 0, CrewChoice.EVERYONE, 0, true, his.home()));
        helper.assertTrue(hers.routes().equals(List.of(herRoute)), "Her route was changed: " + hers.routes());
        helper.assertTrue(!LogisticsBoard.kind(other, new KindSet(hers.home(), HaulKind.DUMP, true, CrewChoice.EVERYONE))
                && !hers.ledger().routes().paused(level.getServer(), hers.home(), HaulKind.DUMP), "Her Dump chests were paused by the other player");
        var view = LogisticsBoard.view(other, Optional.of(hers.home()));
        helper.assertTrue(view.routes().stream().allMatch(line -> line.route().owner().equals(other.getUUID()))
                && view.chests().stream().noneMatch(chest -> chest.pos().equals(hers.at(FIRST)) || chest.pos().equals(hers.at(SECOND))), "The page shows him what is hers");
        // Without the Controller nothing is changed either.
        ServerPlayer bare = WrightsGameTestsStorage.player(helper, "Bare");
        helper.assertTrue(LogisticsBoard.save(bare, hers.route(FIRST, SECOND, Much.ALL, 0)) == Saved.REFUSED, "Saved without a Controller");
        helper.onEachTick(() -> {
            helper.assertTrue(herFrom.countItem(Items.COBBLESTONE) + herTo.countItem(Items.COBBLESTONE) + hers.carried(Items.COBBLESTONE) == 12, "Her cobblestone is not 12");
            helper.assertTrue(from.countItem(Items.COBBLESTONE) + to.countItem(Items.COBBLESTONE) + his.carried(Items.COBBLESTONE) == 13, "His cobblestone is not 13");
        });
        helper.succeedWhen(() -> {
            hers.done(herTo.countItem(Items.COBBLESTONE) == 12, herRoute, State.NOTHING, herTo.countItem(Items.COBBLESTONE) + " of hers");
            his.done(to.countItem(Items.COBBLESTONE) == 13, hisRoute, State.NOTHING, to.countItem(Items.COBBLESTONE) + " of his");
        });
    }

    /** All that the page is told comes through as it was sent. */
    @GameTest(template = "test_empty")
    public static void thePageArrivesWholeAtThePlayer(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Reader", 2);
        scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 3));
        scene.chest(SECOND, ChestRole.DUMP, null);
        for (Much much : Much.values()) {
            scene.save(scene.route(much == Much.HALF ? null : FIRST, SECOND, much, 7, Rule.take(COBBLE), Rule.takeTag(ResourceLocation.parse("minecraft:planks"))));
        }
        View view = LogisticsBoard.view(scene.owner(), Optional.empty());
        helper.assertTrue(view.routes().size() == 4 && view.kinds().size() == 3 && view.chests().size() == 2 && view.wrights() == 2, "The page lacks something: " + view);
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        View.STREAM_CODEC.encode(buf, view);
        View read = View.STREAM_CODEC.decode(buf);
        helper.assertTrue(read.equals(view) && buf.readableBytes() == 0, "It came as " + read + ", was " + view);
        helper.succeed();
    }

    // ------------------------------------------------------------------ what goes on by itself

    private static WaitReason reason(Scene scene, BlockPos chest) {
        var wait = StorageWaits.of(scene.at(chest));
        return wait == null ? null : wait.reason();
    }

    private static long day(GameTestHelper helper) {
        return Levels.time(helper.getLevel().getServer().overworld()) / 24000L;
    }

    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void pausedDumpChestsAreLeftAloneSayWhyAndTheLoadInTheAirArrives(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Dumper", 1);
        int load = com.wrights.WrightsConfig.haulCarry(com.wrights.drone.WrightTier.SCOUT);
        var dump = scene.chest(FIRST, ChestRole.DUMP, null, new ItemStack(Items.COBBLESTONE, load * 2 + 1));
        var store = scene.chest(SECOND, ChestRole.STORAGE, null);
        scene.kept(Items.COBBLESTONE, load * 2 + 1, FIRST, SECOND);
        int[] step = new int[1];
        long[] day = new long[1];
        helper.onEachTick(() -> {
            if (step[0] == 0 && scene.carried(Items.COBBLESTONE) > 0) {
                scene.pause(HaulKind.DUMP, true);
                day[0] = day(helper);
                step[0] = 1;
            }
        });
        helper.succeedWhen(() -> {
            if (step[0] <= 1) {
                helper.assertTrue(scene.settled(step[0] == 1 && store.countItem(Items.COBBLESTONE) == load && dump.countItem(Items.COBBLESTONE) == load + 1),
                        "Not paused and settled: " + store.countItem(Items.COBBLESTONE) + " stored");
                helper.assertTrue(reason(scene, FIRST) == WaitReason.PAUSED, "The Dump chest says " + reason(scene, FIRST));
                var line = LogisticsBoard.view(scene.owner(), Optional.empty()).kinds().get(HaulKind.DUMP.ordinal());
                // The count starts again at midnight, which may come in the middle of this test.
                helper.assertTrue(line.paused() && line.chests() == 1 && (line.today() == 1 || line.today() == 0 && day(helper) != day[0]), "The page says " + line);
                scene.pause(HaulKind.DUMP, false);
                helper.assertTrue(reason(scene, FIRST) == null, "It still says it is paused: " + reason(scene, FIRST));
                scene.quiet()[0] = -1L;
                step[0] = 2;
            }
            helper.assertTrue(scene.settled(store.countItem(Items.COBBLESTONE) == load * 2 + 1 && dump.isEmpty()), store.countItem(Items.COBBLESTONE) + " stored after it was turned on");
        });
    }

    /** While Request chests are paused, what lies in a Dump chest goes to Storage and not to them. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void pausedRequestChestsAreNotFilledFromAnywhere(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Requester", 1);
        var dump = scene.chest(FIRST, ChestRole.DUMP, null);
        var store = scene.chest(SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 10));
        var request = scene.chest(THIRD, ChestRole.REQUEST, ChestFilter.request(Map.of(COBBLE, 6)));
        scene.pause(HaulKind.REQUEST, true);
        dump.setItem(0, new ItemStack(Items.COBBLESTONE, 5));
        scene.look(FIRST);
        scene.kept(Items.COBBLESTONE, 15, FIRST, SECOND, THIRD);
        boolean[] on = new boolean[1];
        helper.onEachTick(() -> helper.assertTrue(on[0] || request.isEmpty(), "A paused Request chest was filled"));
        helper.succeedWhen(() -> {
            if (!on[0]) {
                helper.assertTrue(scene.settled(store.countItem(Items.COBBLESTONE) == 15 && dump.isEmpty()), store.countItem(Items.COBBLESTONE) + " stored");
                helper.assertTrue(reason(scene, THIRD) == WaitReason.PAUSED, "The Request chest says " + reason(scene, THIRD));
                on[0] = true;
                scene.pause(HaulKind.REQUEST, false);
                scene.quiet()[0] = -1L;
            }
            helper.assertTrue(scene.settled(request.countItem(Items.COBBLESTONE) == 6 && store.countItem(Items.COBBLESTONE) == 9), request.countItem(Items.COBBLESTONE) + " of 6 after it was turned on");
        });
    }

    /** Paused machines are neither fed nor emptied by themselves. A route of the player's may still do either. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void pausedMachinesAreLeftAloneAndARouteMayStillFeedOne(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Smelter", 1);
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(scene.owner().getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        var level = helper.getLevel();
        var store = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.RAW_IRON, 10));
        level.setBlockAndUpdate(helper.absolutePos(SECOND), Blocks.FURNACE.defaultBlockState());
        var tagged = StorageNets.tag(scene.owner(), level, helper.absolutePos(SECOND), ChestRole.MACHINE, ChestFilter.rules(List.of(Rule.take(ResourceLocation.parse("minecraft:raw_iron")))));
        helper.assertTrue(tagged.ok(), "Could not tag the furnace: " + tagged.outcome());
        scene.pause(HaulKind.MACHINE, true);
        Container furnace = (Container) level.getBlockEntity(helper.absolutePos(SECOND));
        furnace.setItem(2, new ItemStack(Items.IRON_INGOT, 40));
        scene.look(SECOND);
        scene.kept(Items.RAW_IRON, 10, FIRST, SECOND);
        scene.kept(Items.IRON_INGOT, 40, FIRST, SECOND);
        HaulRoute[] route = new HaulRoute[1];
        helper.runAfterDelay(140, () -> {
            helper.assertTrue(store.countItem(Items.RAW_IRON) == 10 && furnace.getItem(2).getCount() == 40 && scene.trips().isEmpty(), "A paused machine was fed or emptied");
            helper.assertTrue(reason(scene, SECOND) == WaitReason.PAUSED, "The machine says " + reason(scene, SECOND));
            route[0] = scene.save(scene.route(FIRST, SECOND, Much.KEEP, 8, Rule.take(ResourceLocation.parse("minecraft:raw_iron"))));
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(route[0] != null, "Not yet");
            scene.done(furnace.getItem(0).getCount() == 8 && store.countItem(Items.RAW_IRON) == 2 && furnace.getItem(2).getCount() == 40, route[0], State.ENOUGH, furnace.getItem(0).getCount() + " of 8 in the furnace");
        });
    }

    // ------------------------------------------------------------------ what it costs

    /**
     * 200 chests and 32 routes that all have to be looked at, with nothing to carry: the dearest look there is, for a
     * port asks again once a second as long as there is nothing to do.
     */
    @GameTest(batch = "routes_cost", template = "test_empty", timeoutTicks = 400)
    public static void manyRoutesAndChestsCostLittle(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Merchant", 0);
        var level = helper.getLevel();
        var server = level.getServer();
        var ledger = scene.ledger();
        Item[] kinds = BuiltInRegistries.ITEM.stream().filter(item -> item.getDefaultMaxStackSize() == 64 && item != Items.BEDROCK).skip(1).limit(400).toArray(Item[]::new);
        List<GlobalPos> chests = new ArrayList<>();
        BlockPos sky = helper.absolutePos(new BlockPos(0, 40, 0));
        for (int i = 0; i < 200; i++) {
            BlockPos at = sky.offset(i % 15, 0, i / 15);
            level.setBlockAndUpdate(at, Blocks.BARREL.defaultBlockState());
            Container barrel = (Container) level.getBlockEntity(at);
            for (int slot = 0; slot < 27; slot++) {
                barrel.setItem(slot, new ItemStack(kinds[(i * 27 + slot) % kinds.length], 32));
            }
            GlobalPos pos = GlobalPos.of(level.dimension(), at);
            // A chest a route goes to takes none of what it brings: every line of every route is tried and carries nothing.
            ledger.put(new ChestTag(pos, null, scene.owner().getUUID(), scene.home(), ChestRole.STORAGE, i < 32 ? ChestFilter.pick(List.of(ResourceLocation.parse("minecraft:bedrock")), List.of()) : ChestFilter.any(),
                    i % 10, "", false));
            StorageIndex.look(server, ledger, pos);
            chests.add(pos);
        }
        var net = PortStorage.hauls(server, ledger, scene.home());
        helper.assertTrue(net.chests().size() == 200, "The port has " + net.chests().size() + " chests, not 200");
        double without = cost(() -> HaulPlanner.next(server, ledger, level, net, 8));
        // A third from one chest, a third from any Storage by nine names, a third from any Storage with everything.
        for (int i = 0; i < RouteBook.MOST; i++) {
            List<Rule> what = i % 3 == 1 ? IntStream.range(i, i + HaulRoute.MAX_WHAT).mapToObj(kind -> Rule.take(BuiltInRegistries.ITEM.getKey(kinds[kind]))).toList() : List.of();
            Saved saved = LogisticsBoard.save(scene.owner(), new HaulRoute(new UUID(0, 0), scene.owner().getUUID(), "Route " + i, i % 3 == 0 ? chests.get(100 + i) : null, chests.get(i), what,
                    i % 2 == 0 ? Much.ALL : Much.KEEP, 64, CrewChoice.EVERYONE, 0, false, scene.home()));
            helper.assertTrue(saved == Saved.OK, "Route " + i + ": " + saved);
        }
        helper.assertTrue(HaulPlanner.next(server, ledger, level, net, 8) == null, "There is something to carry, so not all of the routes are looked at");
        double with = cost(() -> HaulPlanner.next(server, ledger, level, net, 8));
        // The worst a player can write: every route carries everything from any Storage to another Storage chest, so all
        // but the first go in a circle, and that one leaves more behind than there is.
        HaulRoute[] straight = scene.routes().toArray(HaulRoute[]::new);
        for (int i = 0; i < straight.length; i++) {
            ledger.put(ledger.tag(chests.get(i)).withFilter(ChestFilter.any()));
            HaulRoute old = straight[i];
            ledger.routes().put(new HaulRoute(old.id(), old.owner(), old.name(), null, chests.get(i), List.of(), Much.LEAVE, 1_000_000, old.who(), 0, false, old.home()));
        }
        var open = PortStorage.hauls(server, ledger, scene.home());
        helper.assertTrue(HaulPlanner.next(server, ledger, level, open, 8) == null, "Something is carried though all of it is to be left");
        double leave = cost(() -> HaulPlanner.next(server, ledger, level, open, 8));
        double page = cost(() -> LogisticsBoard.view(scene.owner(), Optional.empty()));
        WrightsMod.LOGGER.info("MEASURE routes: 200 chests, {} routes, nothing to carry: one look {} ms with the routes, {} ms when each carries everything from any Storage, {} ms without, once a second for each network; the page {} ms, once a second while it is open",
                RouteBook.MOST, String.format(java.util.Locale.ROOT, "%.3f", with), String.format(java.util.Locale.ROOT, "%.3f", leave), String.format(java.util.Locale.ROOT, "%.3f", without), String.format(java.util.Locale.ROOT, "%.3f", page));
        for (GlobalPos chest : chests) {
            ledger.remove(chest);
            ((Container) level.getBlockEntity(chest.pos())).clearContent();
            level.removeBlock(chest.pos(), false);
        }
        // Many times what it takes, so that a slow machine does not fail it: a tick has 50.
        helper.assertTrue(with < 25.0D, "One look at the routes takes " + with + " ms");
        helper.succeed();
    }

    /** Milliseconds for one run, the middle of many after a warm start. */
    private static double cost(Runnable run) {
        for (int i = 0; i < 60; i++) {
            run.run();
        }
        long[] took = new long[41];
        for (int i = 0; i < took.length; i++) {
            long start = System.nanoTime();
            run.run();
            took[i] = System.nanoTime() - start;
        }
        java.util.Arrays.sort(took);
        return took[took.length / 2] / 1_000_000.0D;
    }

    // ------------------------------------------------------------------ several blocks, and sides

    private static HaulRoute route(Scene scene, List<HaulRoute.End> from, List<HaulRoute.End> to, Much much, int count, Rule... what) {
        return new HaulRoute(new UUID(0L, 0L), scene.owner().getUUID(), "Route", from, to, List.of(what), much, count, CrewChoice.EVERYONE, 0, false, scene.home());
    }

    private static HaulRoute.End end(Scene scene, BlockPos at, net.minecraft.core.Direction... sides) {
        int all = 0;
        for (net.minecraft.core.Direction side : sides) {
            all |= com.wrights.logistics.SideTag.bit(side);
        }
        return new HaulRoute.End(scene.at(at), all);
    }

    /** Three routes and nothing else run a furnace: ore in at the top, coal in at the side, ingots out at the bottom. Its own tag says nothing of any of it. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void routesByChosenSidesRunAFurnace(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Sides", 3);
        BlockPos block = new BlockPos(1, 1, 2);
        int ore = 11;
        var ores = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.RAW_IRON, ore));
        var coals = scene.chest(SECOND, ChestRole.SUPPLY, null, new ItemStack(Items.COAL, 20));
        var ingots = scene.chest(THIRD, ChestRole.SUPPLY, null);
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(block), Blocks.FURNACE.defaultBlockState());
        var furnace = (Container) helper.getLevel().getBlockEntity(helper.absolutePos(block));
        var side = com.wrights.logistics.StorageEdits.side(scene.owner(), com.wrights.network.StoragePayloads.SideEdit.click(helper.absolutePos(block), ChestRole.REQUEST, net.minecraft.core.Direction.WEST));
        helper.assertTrue(side.ok(), "The furnace was not tagged: " + side.outcome());
        scene.save(route(scene, List.of(end(scene, FIRST)), List.of(end(scene, block, net.minecraft.core.Direction.UP)), Much.KEEP, 5, Rule.take(ResourceLocation.parse("minecraft:raw_iron"))));
        scene.save(route(scene, List.of(end(scene, SECOND)), List.of(end(scene, block, net.minecraft.core.Direction.EAST)), Much.KEEP, 3, Rule.takeTag(ResourceLocation.parse("minecraft:coals"))));
        scene.save(route(scene, List.of(end(scene, block, net.minecraft.core.Direction.DOWN)), List.of(end(scene, THIRD)), Much.ALL, 0));
        int[] most = {0, 0};
        helper.onEachTick(() -> {
            int iron = scene.carried(Items.RAW_IRON) + scene.carried(Items.IRON_INGOT) + scene.lying(Items.RAW_IRON) + scene.lying(Items.IRON_INGOT);
            for (Container each : List.of(ores, coals, ingots, furnace)) {
                iron += each.countItem(Items.RAW_IRON) + each.countItem(Items.IRON_INGOT);
            }
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
            helper.assertTrue(furnace.getItem(0).getCount() <= 5 && furnace.getItem(1).getCount() <= 3, "Too much was brought: " + furnace.getItem(0) + ", " + furnace.getItem(1));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL), "As fuel lies " + furnace.getItem(1));
            helper.assertTrue(ingots.countItem(Items.COAL) + ingots.countItem(Items.RAW_IRON) == 0, "What was put in was carried out again");
            most[0] = Math.max(most[0], furnace.getItem(0).getCount());
            most[1] = Math.max(most[1], furnace.getItem(1).getCount());
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(ingots.countItem(Items.IRON_INGOT) == ore && scene.trips().isEmpty(), "Not all smelted yet: " + ingots.countItem(Items.IRON_INGOT) + " of " + ore);
            helper.assertTrue(most[0] == 5 && most[1] == 3, "It was never filled up: " + most[0] + " and " + most[1]);
        });
    }

    /** Two blocks to take from and two to keep a number in, all in one route. The first of each comes first. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void oneRouteServesSeveralBlocks(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Several", 2);
        BlockPos fourth = new BlockPos(1, 1, 2);
        var one = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 9));
        var two = scene.chest(SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 30));
        var here = scene.chest(THIRD, ChestRole.SUPPLY, null);
        var there = scene.chest(fourth, ChestRole.SUPPLY, null);
        scene.kept(Items.COBBLESTONE, 39, FIRST, SECOND, THIRD, fourth);
        HaulRoute route = scene.save(route(scene, List.of(end(scene, FIRST), end(scene, SECOND)), List.of(end(scene, THIRD), end(scene, fourth)), Much.KEEP, 12, Rule.take(COBBLE)));
        helper.assertTrue(route.sources().size() == 2 && route.targets().size() == 2, "Saved as " + route);
        // A chest is the same all round, so a side chosen for it is not kept.
        HaulRoute sides = scene.save(new HaulRoute(route.id(), route.owner(), route.name(), route.sources(), List.of(end(scene, THIRD, net.minecraft.core.Direction.UP), end(scene, fourth)),
                route.what(), route.much(), route.count(), route.who(), 0, false, route.home()));
        helper.assertTrue(!sides.targets().getFirst().chosen(), "A barrel is used by one side");
        helper.onEachTick(() -> helper.assertTrue(here.countItem(Items.COBBLESTONE) <= 12 && there.countItem(Items.COBBLESTONE) <= 12,
                "Too many were brought: " + here.countItem(Items.COBBLESTONE) + " and " + there.countItem(Items.COBBLESTONE)));
        helper.succeedWhen(() -> scene.done(here.countItem(Items.COBBLESTONE) == 12 && there.countItem(Items.COBBLESTONE) == 12 && one.countItem(Items.COBBLESTONE) == 0 && two.countItem(Items.COBBLESTONE) == 15,
                route, State.ENOUGH, here.countItem(Items.COBBLESTONE) + " and " + there.countItem(Items.COBBLESTONE) + ", left " + one.countItem(Items.COBBLESTONE) + " and " + two.countItem(Items.COBBLESTONE)));
    }

    /** One of the blocks is taken away while the route runs: the others go on, and nothing is lost. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void aRouteGoesOnWhenOneOfItsBlocksIsGone(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Goes on", 2);
        BlockPos fourth = new BlockPos(1, 1, 2);
        scene.chest(FIRST, ChestRole.STORAGE, null);
        scene.chest(SECOND, ChestRole.STORAGE, null, new ItemStack(Items.COBBLESTONE, 20));
        var to = scene.chest(THIRD, ChestRole.SUPPLY, null);
        scene.kept(Items.COBBLESTONE, 20, FIRST, SECOND, THIRD, fourth);
        scene.save(route(scene, List.of(end(scene, FIRST), end(scene, SECOND)), List.of(end(scene, THIRD)), Much.ALL, 0, Rule.take(COBBLE)));
        helper.getLevel().destroyBlock(helper.absolutePos(FIRST), true);
        helper.succeedWhen(() -> helper.assertTrue(scene.settled(to.countItem(Items.COBBLESTONE) == 20), "Not all brought yet: " + to.countItem(Items.COBBLESTONE)));
    }

    // ------------------------------------------------------------------ all sides

    private static final BlockPos BLOCK = new BlockPos(1, 1, 2);

    private static Rule rule(Item item) {
        return Rule.take(BuiltInRegistries.ITEM.getKey(item));
    }

    private static void side(Scene scene, ChestRole role, int sides) {
        com.wrights.research.ResearchLedger.get(scene.helper().getLevel().getServer()).finish(scene.owner().getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        var outcome = com.wrights.logistics.StorageEdits.side(scene.owner(), com.wrights.network.StoragePayloads.SideEdit.add(scene.helper().absolutePos(BLOCK), role, sides));
        scene.helper().assertTrue(outcome.ok(), role + " was not set: " + outcome.outcome());
    }

    /** A furnace that has the Machine role on every side and is told nothing, or one with a tag that only empties it. */
    private static Container furnace(Scene scene, boolean machine) {
        BlockPos pos = scene.helper().absolutePos(BLOCK);
        scene.helper().getLevel().setBlockAndUpdate(pos, Blocks.FURNACE.defaultBlockState());
        side(scene, machine ? ChestRole.MACHINE : ChestRole.REQUEST, machine ? com.wrights.logistics.SideTag.ALL : com.wrights.logistics.SideTag.bit(net.minecraft.core.Direction.WEST));
        return (Container) scene.helper().getLevel().getBlockEntity(pos);
    }

    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void routesToAllSidesOfAFurnaceFindTheRightOne(GameTestHelper helper) {
        allSides(helper, true);
    }

    /** The same when the tag of the furnace says nothing of ore, coal or ingots. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void routesToAllSidesGoPastATagThatSaysNothingOfThem(GameTestHelper helper) {
        allSides(helper, false);
    }

    /** What a player saw: iron ore to all sides of a furnace was "not taken". The ore goes in at the top, coal at a side, and only ingots come out. */
    private static void allSides(GameTestHelper helper, boolean machine) {
        Scene scene = Scene.of(helper, "All sides", 3);
        int ore = 9;
        var ores = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.IRON_ORE, ore));
        var coals = scene.chest(SECOND, ChestRole.SUPPLY, null, new ItemStack(Items.COAL, 20));
        var ingots = scene.chest(THIRD, ChestRole.SUPPLY, null);
        var furnace = furnace(scene, machine);
        HaulRoute in = scene.save(scene.route(FIRST, BLOCK, Much.ALL, 0, rule(Items.IRON_ORE)));
        helper.assertTrue(in.targets().getFirst().sides() == com.wrights.logistics.SideTag.ALL, "Not all sides: " + in);
        scene.look(FIRST);
        helper.assertTrue(scene.state(in) == State.READY, "Iron ore for all sides of a furnace is told as " + scene.state(in));
        scene.save(scene.route(SECOND, BLOCK, Much.KEEP, 3, rule(Items.COAL)));
        scene.save(scene.route(BLOCK, THIRD, Much.ALL, 0));
        helper.onEachTick(() -> {
            int iron = scene.carried(Items.IRON_ORE) + scene.carried(Items.IRON_INGOT) + scene.lying(Items.IRON_ORE) + scene.lying(Items.IRON_INGOT);
            for (Container each : List.of(ores, coals, ingots, furnace)) {
                iron += each.countItem(Items.IRON_ORE) + each.countItem(Items.IRON_INGOT);
            }
            helper.assertTrue(iron == ore, "Iron was lost or made: " + iron + " of " + ore);
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.IRON_ORE), "To smelt lies " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL) && furnace.getItem(1).getCount() <= 3, "As fuel lies " + furnace.getItem(1));
            helper.assertTrue(ingots.countItem(Items.COAL) + ingots.countItem(Items.IRON_ORE) == 0, "What was put in was carried out again");
        });
        helper.succeedWhen(() -> helper.assertTrue(ingots.countItem(Items.IRON_INGOT) == ore && scene.trips().isEmpty(), "Not all smelted yet: " + ingots.countItem(Items.IRON_INGOT) + " of " + ore));
    }

    /** Logs can be smelted and burned. With all sides they are something to smelt, and never end up as fuel. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void logsToAllSidesOfAFurnaceAreNotBurned(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Logs", 2);
        scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.OAK_LOG, 64), new ItemStack(Items.OAK_LOG, 16));
        var furnace = furnace(scene, true);
        scene.kept(Items.OAK_LOG, 80, FIRST, BLOCK);
        HaulRoute route = scene.save(scene.route(FIRST, BLOCK, Much.ALL, 0, rule(Items.OAK_LOG)));
        helper.onEachTick(() -> helper.assertTrue(furnace.getItem(1).isEmpty(), "As fuel lies " + furnace.getItem(1)));
        helper.succeedWhen(() -> scene.done(furnace.getItem(0).getCount() == 64, route, State.ENOUGH, furnace.getItem(0) + " to smelt"));
    }

    /** Only when every side has been asked is it said that none takes it, and nothing leaves the chest. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aBlockThatRefusesOnEverySideIsSaidSo(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Refused", 2);
        var from = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.DIRT, 9), new ItemStack(Items.GRAVEL, 9));
        furnace(scene, true);
        var mill = WrightsGameTestsMill.unknown(helper.getLevel(), helper.absolutePos(THIRD), 1, 64, stack -> stack.is(Items.SAND));
        var north = mill.side(net.minecraft.core.Direction.NORTH, 64, stack -> stack.is(Items.SAND));
        var tagged = com.wrights.logistics.StorageEdits.side(scene.owner(), com.wrights.network.StoragePayloads.SideEdit.click(helper.absolutePos(THIRD), ChestRole.DUMP, net.minecraft.core.Direction.DOWN));
        helper.assertTrue(tagged.ok(), "The mill was not tagged: " + tagged.outcome());
        HaulRoute dirt = scene.save(scene.route(FIRST, BLOCK, Much.ALL, 0, rule(Items.DIRT)));
        HaulRoute gravel = scene.save(scene.route(FIRST, THIRD, Much.ALL, 0, rule(Items.GRAVEL)));
        HaulRoute some = scene.save(route(scene, List.of(end(scene, FIRST)), List.of(end(scene, THIRD, net.minecraft.core.Direction.UP, net.minecraft.core.Direction.NORTH)), Much.ALL, 0, rule(Items.GRAVEL)));
        helper.onEachTick(() -> {
            helper.assertTrue(from.countItem(Items.DIRT) == 9 && from.countItem(Items.GRAVEL) == 9 && scene.trips().isEmpty(), "Something was sent for");
            helper.assertTrue(mill.in(Items.GRAVEL) == 0 && north.getStackInSlot(0).isEmpty(), "Gravel went into the mill");
        });
        helper.runAfterDelay(200, () -> {
            for (HaulRoute route : List.of(dirt, gravel, some)) {
                helper.assertTrue(scene.state(route) == State.NO_SIDE, route.what() + " is told as " + scene.state(route));
            }
            helper.succeed();
        });
    }

    /** The top holds three and the north the rest: what the first side has no room for goes in at the next. The bottom is not touched. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void whatTheFirstSideHasNoRoomForGoesToTheNext(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Next side", 1);
        var from = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.SAND, 11));
        var mill = WrightsGameTestsMill.unknown(helper.getLevel(), helper.absolutePos(BLOCK), 1, 3, stack -> stack.is(Items.SAND));
        var north = mill.side(net.minecraft.core.Direction.NORTH, 64, stack -> stack.is(Items.SAND));
        var south = mill.side(net.minecraft.core.Direction.SOUTH, 64, stack -> stack.is(Items.GRAVEL));
        var bottom = mill.side(net.minecraft.core.Direction.DOWN, 64, stack -> true);
        side(scene, ChestRole.REQUEST, com.wrights.logistics.SideTag.bit(net.minecraft.core.Direction.SOUTH));
        HaulRoute route = scene.save(scene.route(FIRST, BLOCK, Much.ALL, 0, rule(Items.SAND)));
        helper.onEachTick(() -> {
            int all = from.countItem(Items.SAND) + scene.carried(Items.SAND) + scene.lying(Items.SAND) + mill.in(Items.SAND) + north.getStackInSlot(0).getCount();
            helper.assertTrue(all == 11, "There are " + all + " sand, not 11");
            helper.assertTrue(south.getStackInSlot(0).isEmpty() && bottom.getStackInSlot(0).isEmpty(), "Sand went in at a later side");
            helper.assertTrue(north.getStackInSlot(0).isEmpty() || mill.in(Items.SAND) == 3, "The top was not filled first");
        });
        helper.succeedWhen(() -> scene.done(mill.in(Items.SAND) == 3 && north.getStackInSlot(0).getCount() == 8, route, State.NOTHING, mill.in(Items.SAND) + " and " + north.getStackInSlot(0)));
    }

    /** Five sides refuse, and the sixth is the bottom. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void theBottomIsTriedLast(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Bottom", 1);
        var from = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.SAND, 11));
        var mill = WrightsGameTestsMill.unknown(helper.getLevel(), helper.absolutePos(BLOCK), 1, 64, stack -> stack.is(Items.GRAVEL));
        var north = mill.side(net.minecraft.core.Direction.NORTH, 64, stack -> stack.is(Items.GRAVEL));
        var bottom = mill.side(net.minecraft.core.Direction.DOWN, 64, stack -> stack.is(Items.SAND));
        side(scene, ChestRole.REQUEST, com.wrights.logistics.SideTag.bit(net.minecraft.core.Direction.NORTH));
        HaulRoute route = scene.save(scene.route(FIRST, BLOCK, Much.ALL, 0, rule(Items.SAND)));
        helper.onEachTick(() -> {
            int all = from.countItem(Items.SAND) + scene.carried(Items.SAND) + scene.lying(Items.SAND) + bottom.getStackInSlot(0).getCount();
            helper.assertTrue(all == 11 && north.getStackInSlot(0).isEmpty() && mill.in(Items.SAND) == 0, "There are " + all + " sand, not 11");
        });
        helper.succeedWhen(() -> scene.done(bottom.getStackInSlot(0).getCount() == 11, route, State.NOTHING, bottom.getStackInSlot(0) + " at the bottom"));
    }

    /** A Request on every side of a furnace: ore and coal find their slots, and dirt, which no side takes, is told. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void aRequestOnAllSidesTriesThemAll(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Asks", 2);
        scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.IRON_ORE, 4), new ItemStack(Items.COAL, 4), new ItemStack(Items.DIRT, 9));
        var furnace = furnace(scene, false);
        int part = scene.ledger().tag(scene.at(BLOCK)).parts().getFirst().id();
        var all = com.wrights.logistics.StorageEdits.side(scene.owner(), com.wrights.network.StoragePayloads.SideEdit.sides(helper.absolutePos(BLOCK), part, com.wrights.logistics.SideTag.ALL));
        helper.assertTrue(all.ok(), "Not on all sides: " + all.outcome());
        for (Item item : List.of(Items.IRON_ORE, Items.COAL, Items.DIRT)) {
            var asked = com.wrights.logistics.StorageEdits.setWant(scene.owner(), new com.wrights.network.StoragePayloads.SetWant(helper.absolutePos(BLOCK), BuiltInRegistries.ITEM.getKey(item), 4, part));
            helper.assertTrue(asked.ok(), item + " could not be asked for: " + asked.outcome());
        }
        boolean[] came = new boolean[2];
        helper.onEachTick(() -> {
            helper.assertTrue(furnace.getItem(0).isEmpty() || furnace.getItem(0).is(Items.IRON_ORE), "To smelt lies " + furnace.getItem(0));
            helper.assertTrue(furnace.getItem(1).isEmpty() || furnace.getItem(1).is(Items.COAL), "As fuel lies " + furnace.getItem(1));
            came[0] |= !furnace.getItem(0).isEmpty();
            came[1] |= !furnace.getItem(1).isEmpty();
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(came[0] && came[1], "Ore came: " + came[0] + ", coal came: " + came[1]);
            var wait = StorageWaits.of(scene.at(BLOCK));
            helper.assertTrue(wait != null && wait.reason() == WaitReason.NO_SIDE && wait.item() == Items.DIRT, "The furnace waits for " + wait);
        });
    }

    /** A machine on the list, told to be fed sand. Its top refuses it and its north side takes it. */
    @GameTest(template = "test_empty", timeoutTicks = 2400)
    public static void aMachineIsFedAtTheFirstSideThatTakesIt(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Fed", 1);
        var from = scene.chest(FIRST, ChestRole.STORAGE, null, new ItemStack(Items.SAND, 12));
        var mill = WrightsGameTestsMill.place(helper.getLevel(), helper.absolutePos(BLOCK), 1, 64, stack -> stack.is(Items.GRAVEL));
        var north = mill.side(net.minecraft.core.Direction.NORTH, 64, stack -> stack.is(Items.SAND));
        com.wrights.research.ResearchLedger.get(helper.getLevel().getServer()).finish(scene.owner().getUUID(), com.wrights.research.ResearchNode.MACHINE_FEEDING);
        var outcome = StorageNets.tag(scene.owner(), helper.getLevel(), helper.absolutePos(BLOCK), ChestRole.MACHINE, ChestFilter.rules(List.of(rule(Items.SAND))), scene.port().getBlockPos());
        helper.assertTrue(outcome.ok(), "The mill could not be tagged: " + outcome.outcome());
        helper.onEachTick(() -> {
            int all = from.countItem(Items.SAND) + scene.carried(Items.SAND) + scene.lying(Items.SAND) + north.getStackInSlot(0).getCount();
            helper.assertTrue(all == 12 && mill.in(Items.SAND) == 0, "There are " + all + " sand, not 12");
        });
        helper.succeedWhen(() -> helper.assertTrue(north.getStackInSlot(0).getCount() == 12 && scene.trips().isEmpty(), "Fed " + north.getStackInSlot(0)));
    }

    // ------------------------------------------------------------------ changing a route

    /** The player changes where a route goes while a wright is on its way with a load. It keeps its id, place and pause, and nothing is lost. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void aRouteIsChangedWhileAWrightCarriesForIt(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Editor", 1);
        var from = scene.chest(FIRST, ChestRole.SUPPLY, null, new ItemStack(Items.COBBLESTONE, 30));
        var old = scene.chest(SECOND, ChestRole.SUPPLY, null);
        var next = scene.chest(THIRD, ChestRole.SUPPLY, null);
        scene.kept(Items.COBBLESTONE, 30, FIRST, SECOND, THIRD);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        HaulRoute other = scene.save(scene.route(SECOND, THIRD, Much.ALL, 0, Rule.take(DIRT)));
        scene.control(other, RoutesControl.PAUSE);
        boolean[] changed = new boolean[1];
        int[] there = new int[1];
        helper.onEachTick(() -> {
            if (!changed[0] && scene.carried(Items.COBBLESTONE) > 0) {
                changed[0] = true;
                there[0] = old.countItem(Items.COBBLESTONE) + scene.carried(Items.COBBLESTONE);
                HaulRoute edited = scene.save(new HaulRoute(route.id(), route.owner(), "Changed", route.from(), scene.at(THIRD), route.what(), Much.ALL, 0, CrewChoice.EVERYONE, 1, false, route.home()));
                helper.assertTrue(edited.id().equals(route.id()) && edited.name().equals("Changed") && edited.to().equals(scene.at(THIRD)) && !edited.paused(), "Saved as " + edited);
                helper.assertTrue(scene.ids().equals(List.of(route.id(), other.id())), "The routes changed places");
                helper.assertTrue(scene.routes().getLast().paused(), "The other route goes on");
            }
            helper.assertTrue(!changed[0] || old.countItem(Items.COBBLESTONE) <= there[0], "More was brought to the chest the route no longer goes to");
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(changed[0], "No wright has fetched anything yet");
            helper.assertTrue(scene.settled(from.countItem(Items.COBBLESTONE) == 0 && old.countItem(Items.COBBLESTONE) + next.countItem(Items.COBBLESTONE) == 30 && next.countItem(Items.COBBLESTONE) >= 22),
                    "Not all brought yet: " + next.countItem(Items.COBBLESTONE));
        });
    }

    /** A page that was open while the route was deleted does not make it again, and a route is not saved with an item that is none. */
    @GameTest(template = "test_empty")
    public static void aDeletedRouteIsNotSavedAgain(GameTestHelper helper) {
        Scene scene = Scene.of(helper, "Late", 0);
        scene.chest(FIRST, ChestRole.STORAGE, null);
        scene.chest(SECOND, ChestRole.STORAGE, null);
        HaulRoute route = scene.save(scene.route(FIRST, SECOND, Much.ALL, 0, Rule.take(COBBLE)));
        Saved wrong = LogisticsBoard.save(scene.owner(), new HaulRoute(route.id(), route.owner(), "Wrong", route.from(), route.to(), List.of(Rule.take(ResourceLocation.parse("wrights:nothing_at_all"))),
                Much.ALL, 0, CrewChoice.EVERYONE, 0, false, route.home()));
        helper.assertTrue(wrong == Saved.UNKNOWN && scene.routes().equals(List.of(route)), "An item that is none: " + wrong);
        scene.control(route, RoutesControl.DELETE);
        Saved saved = LogisticsBoard.save(scene.owner(), route);
        helper.assertTrue(saved == Saved.GONE && scene.routes().isEmpty(), "The deleted route was saved: " + saved);
        helper.succeed();
    }
}
