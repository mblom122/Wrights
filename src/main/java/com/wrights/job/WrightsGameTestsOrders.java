package com.wrights.job;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.MineLaunch;
import com.wrights.dig.DigMode;
import com.wrights.drone.ModuleSlot;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightModules;
import com.wrights.item.ModItems;
import com.wrights.job.WrightsGameTestsSurvey.Camp;
import com.wrights.network.OrePayloads;
import com.wrights.ore.OreBoard;
import com.wrights.ore.OreDig;
import com.wrights.ore.OreOrder;
import com.wrights.ore.OreOrder.State;
import com.wrights.ore.OreOrders;
import com.wrights.ore.OreStock;
import com.wrights.ore.OreSurvey;
import com.wrights.platform.Chunks;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.research.ResearchLedger;
import com.wrights.research.ResearchNode;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.storage.DigitalLink;

/** Standing orders, for a player who is really on the server, so that the jobs run as they do in the game. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsOrders {
    static final String IRON = "c:ores/iron";
    private static final String GOLD = "c:ores/gold";
    private static final String DIAMOND = "c:ores/diamond";
    private static final String REDSTONE = "c:ores/redstone";
    private static final String LAPIS = "c:ores/lapis";
    static final int VEIN = 12;

    private WrightsGameTestsOrders() {
    }

    /**
     * A port with a chest beside it, and a player who may give orders.
     *
     * @param number where the camp lies. Tests stand up to a thousand blocks apart, so a new one is best ten from the others
     */
    static Camp camp(GameTestHelper helper, int number, int wrights) {
        ServerPlayer player = WrightsGameTestsCarryPlayer.join(helper, new GameProfile(UUID.randomUUID(), "Orders" + number));
        player.setGameMode(GameType.SURVIVAL);
        Camp camp = new Camp(helper, 40 + number, wrights, player);
        var ledger = ResearchLedger.get(player.level().getServer());
        for (ResearchNode node : List.of(ResearchNode.STANDING_ORDER, ResearchNode.KEEP_BLOCKS)) {
            ledger.finish(camp.id, node);
        }
        ledger.takeLenses(camp.id);
        ledger.fitLens(camp.id, 1);
        ledger.fitLens(camp.id, 2);
        player.setInvulnerable(true);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        camp.level.setBlockAndUpdate(chestAt(camp.at.pos()), Blocks.CHEST.defaultBlockState());
        camp.port.setSupplyChest(chestAt(camp.at.pos()));
        return camp;
    }

    static BlockPos chestAt(BlockPos port) {
        return port.north(2);
    }

    static Container chest(Camp camp, BlockPos port) {
        return (Container) camp.level.getBlockEntity(chestAt(port));
    }

    /** A vein of iron under the port, that the map knows of. */
    static boolean awake(Camp camp) {
        return camp.around(1).stream().allMatch(chunk -> camp.level.isPositionEntityTicking(chunk.getMiddleBlockPosition(100)));
    }

    static void vein(Camp camp) {
        for (int i = 0; i < VEIN; i++) {
            camp.level.setBlockAndUpdate(vein(camp, i), Blocks.IRON_ORE.defaultBlockState());
        }
    }

    static BlockPos vein(Camp camp, int index) {
        return camp.middle.getBlockAt(4 + index % 6, 94 + index / 6, 8);
    }

    static long left(Camp camp) {
        return java.util.stream.IntStream.range(0, VEIN).filter(i -> camp.level.getBlockState(vein(camp, i)).is(Blocks.IRON_ORE)).count();
    }

    static void survey(Camp camp, int radius) {
        camp.around(radius).forEach(chunk -> OreSurvey.survey(camp.level, chunk, camp.id, done -> {
        }));
    }

    static boolean order(Camp camp, GlobalPos port, DigMode mode, Map<String, Integer> wants) {
        return OreBoard.order(camp.player, new OrePayloads.MapOrder(port, mode.ordinal(), wants.entrySet().stream().map(each -> new OrePayloads.Want(each.getKey(), 0, each.getValue())).toList()));
    }

    private static void start(Camp camp, int iron) {
        camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(IRON, iron)), "No order was made");
    }

    static OreOrder order(Camp camp) {
        return OreOrders.get(camp.level.getServer()).at(camp.at);
    }

    private static long stock(Camp camp, BlockPos port) {
        return OreStock.count(camp.player, camp.level, port, IRON);
    }

    static List<BuildJob> jobs(Camp camp) {
        return SchematicLibrary.get(camp.level.getServer()).jobsFor(camp.id).stream().filter(job -> !job.finished() && MineLaunch.oresTitle(job.blueprintName())).toList();
    }

    private static void says(Camp camp, State state) {
        camp.check(order(camp) != null && order(camp).state() == state, "It says " + (order(camp) == null ? null : order(camp).state()) + ", stock " + stock(camp, camp.at.pos()) + ", left " + left(camp) + ", jobs " + jobs(camp).size());
    }

    static void over(Camp camp) {
        order(camp, camp.at, DigMode.KEEP, Map.of());
        var library = SchematicLibrary.get(camp.level.getServer());
        List.copyOf(library.jobsFor(camp.id)).forEach(library::removeJob);
        camp.over();
        camp.level.getServer().getPlayerList().remove(camp.player);
    }

    /** It mines what is missing and not one more, and goes on when some is taken out. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void theOrderIsFilledAndFilledAgain(GameTestHelper helper) {
        Camp camp = camp(helper, 1, 2);
        vein(camp);
        survey(camp, 2);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 5 && left(camp) == VEIN - 5 && jobs(camp).isEmpty(), "Stock " + stock(camp, camp.at.pos()) + ", left " + left(camp));
                    chest(camp, camp.at.pos()).clearContent();
                })
                .thenWaitUntil(() -> camp.check(left(camp) == VEIN - 10, "Left " + left(camp)))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) == 5, "The chest is not filled again");
                    camp.check(order(camp, camp.at, DigMode.KEEP, Map.of()) && order(camp) == null, "It does not end");
                    over(camp);
                })
                .thenSucceed();
    }

    static void vein(Camp camp, Block ore) {
        for (int i = 0; i < VEIN; i++) {
            camp.level.setBlockAndUpdate(vein(camp, i), ore.defaultBlockState());
        }
    }

    static long left(Camp camp, Block ore) {
        return java.util.stream.IntStream.range(0, VEIN).filter(i -> camp.level.getBlockState(vein(camp, i)).is(ore)).count();
    }

    /** Digging in creative gives nothing, but an order is about the stock. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderInCreativeIsFilledAndStops(GameTestHelper helper) {
        creative(helper, 100, false);
    }

    /** With instant jobs no wright goes, and the ore still comes to the port. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderWithInstantJobsIsFilledAndStops(GameTestHelper helper) {
        creative(helper, 110, true);
    }

    private static void creative(GameTestHelper helper, int number, boolean instant) {
        Camp camp = camp(helper, number, 2);
        camp.player.setGameMode(GameType.CREATIVE);
        com.wrights.blueprint.BlueprintSessions.get(camp.player).setInstantJobs(instant);
        vein(camp);
        survey(camp, 2);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenIdle(100)
                .thenExecute(() -> {
                    says(camp, State.DONE);
                    camp.check(chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) == 5 && left(camp) == VEIN - 5, "In the chest " + chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) + ", left " + left(camp));
                    // Other digging gives nothing in creative, as before.
                    com.wrights.ore.OreSight.pick(camp.player, IRON);
                    camp.check(OreBoard.mine(camp.player, new OrePayloads.MapMine(camp.at, DigMode.KEEP.ordinal(), 0)), "The map did not start");
                })
                .thenWaitUntil(() -> camp.check(left(camp) == 0 && jobs(camp).isEmpty(), "Left " + left(camp)))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 5, "The map gave ore in creative: " + stock(camp, camp.at.pos()));
                    com.wrights.blueprint.BlueprintSessions.get(camp.player).setInstantJobs(false);
                    over(camp);
                })
                .thenSucceed();
    }

    /** Something eats all the drops. One job is enough to see it, and the order can be started again. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderThatGetsNothingStops(GameTestHelper helper) {
        Camp camp = camp(helper, 120, 2);
        vein(camp);
        survey(camp, 2);
        Consumer<BlockDropsEvent> eats = event -> {
            if (Chunks.at(event.getPos()).equals(camp.middle)) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockDropsEvent.class, eats);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> says(camp, State.NO_GAIN))
                .thenIdle(200)
                .thenExecute(() -> {
                    says(camp, State.NO_GAIN);
                    camp.check(left(camp) == VEIN - 5 && jobs(camp).isEmpty(), "It went on, left " + left(camp));
                    camp.check(order(camp).text().getString().equals("Stopped: the Iron your wrights dug did not reach the stock."), order(camp).text().getString());
                    NeoForge.EVENT_BUS.unregister(eats);
                    start(camp, 5);
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> over(camp))
                .thenSucceed();
    }

    /** Another mod protects the ore. The wrights try a few times and not for ever. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderForOreNobodyMayDigStops(GameTestHelper helper) {
        Camp camp = camp(helper, 130, 2);
        vein(camp);
        survey(camp, 2);
        Consumer<BlockEvent.BreakEvent> guards = event -> {
            if (Chunks.at(event.getPos()).equals(camp.middle)) {
                event.setCanceled(true);
            }
        };
        NeoForge.EVENT_BUS.addListener(BlockEvent.BreakEvent.class, guards);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> says(camp, State.NO_DIG))
                .thenIdle(200)
                .thenExecute(() -> {
                    says(camp, State.NO_DIG);
                    camp.check(left(camp) == VEIN && jobs(camp).isEmpty(), "Left " + left(camp));
                    camp.check(order(camp).text().getString().equals("Stopped: your wrights tried 3 times and got no Iron."), order(camp).text().getString());
                    NeoForge.EVENT_BUS.unregister(guards);
                    over(camp);
                })
                .thenSucceed();
    }

    /** Ore under a banner with a name is left alone. The order says that all the time, also when it tries again. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderSaysWhenTheOreMayNotBeMined(GameTestHelper helper) {
        mayNot(helper, 180, 2);
    }

    /** The same when there is land around that is not loaded and never looked at. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderSaysTheSameWithMoreLandAround(GameTestHelper helper) {
        mayNot(helper, 190, 1);
    }

    private static void mayNot(GameTestHelper helper, int number, int radius) {
        Camp camp = camp(helper, number, 2);
        ItemStack banner = new ItemStack(Items.RED_BANNER);
        banner.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Ours"));
        for (int i = 0; i < 6; i++) {
            camp.level.setBlockAndUpdate(vein(camp, i), Blocks.IRON_ORE.defaultBlockState());
            camp.level.setBlockAndUpdate(vein(camp, i).above(), Blocks.RED_BANNER.defaultBlockState());
            ((net.minecraft.world.level.block.entity.BannerBlockEntity) camp.level.getBlockEntity(vein(camp, i).above())).applyComponentsFromItemStack(banner);
        }
        survey(camp, radius);
        java.util.Set<String> said = new java.util.LinkedHashSet<>();
        boolean[] watching = {false};
        helper.onEachTick(() -> {
            if (watching[0]) {
                said.add(order(camp).text().getString());
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == 6, "Not on the map"))
                .thenExecute(() -> start(camp, 5))
                .thenWaitUntil(() -> says(camp, State.MAY_NOT))
                .thenExecute(() -> watching[0] = true)
                // It tries again twice in this time.
                .thenIdle(1400)
                .thenExecute(() -> {
                    watching[0] = false;
                    camp.check(said.equals(java.util.Set.of("The Iron that is left may not be mined.")), "It said " + said);
                    for (int i = 0; i < 6; i++) {
                        camp.level.removeBlock(vein(camp, i).above(), false);
                    }
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> over(camp))
                .thenSucceed();
    }

    /** In Adventure one job waits, also with a tool for something else in the hand. The order says why and starts no other. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderWaitsInAdventure(GameTestHelper helper) {
        inAdventure(helper, 200, false);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderWaitsInAdventureWithAToolForOtherBlocks(GameTestHelper helper) {
        inAdventure(helper, 210, true);
    }

    private static void inAdventure(GameTestHelper helper, int number, boolean tool) {
        Camp camp = camp(helper, number, 2);
        vein(camp);
        survey(camp, 2);
        java.util.Set<UUID> started = new java.util.HashSet<>();
        helper.onEachTick(() -> jobs(camp).forEach(job -> started.add(job.id())));
        ItemStack held = camp.player.getMainHandItem();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> {
                    start(camp, 5);
                    camp.player.setGameMode(GameType.ADVENTURE);
                    if (tool) {
                        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
                        pick.set(net.minecraft.core.component.DataComponents.CAN_BREAK, new net.minecraft.world.item.AdventureModePredicate(
                                List.of(net.minecraft.advancements.critereon.BlockPredicate.Builder.block().of(Blocks.GOLD_ORE).build()), true));
                        camp.player.getInventory().setItem(30, held);
                        camp.player.setItemInHand(InteractionHand.MAIN_HAND, pick);
                    }
                })
                .thenWaitUntil(() -> says(camp, State.ADVENTURE))
                .thenIdle(1300)
                .thenExecute(() -> {
                    says(camp, State.ADVENTURE);
                    camp.check(order(camp).text().getString().equals("Waiting: you can't mine this in Adventure mode."), order(camp).text().getString());
                    camp.check(left(camp) == VEIN && started.size() == 1 && jobs(camp).getFirst().skipped() == 0, "Left " + left(camp) + ", jobs started " + started.size());
                    camp.player.setGameMode(GameType.SURVIVAL);
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 5 && left(camp) == VEIN - 5 && started.size() == 1, "Stock " + stock(camp, camp.at.pos()) + ", jobs started " + started.size());
                    over(camp);
                })
                .thenSucceed();
    }

    /** One block gives several of these, so fewer blocks are dug. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void redstoneIsNotDugFarOverTheNumber(GameTestHelper helper) {
        gives(helper, 140, REDSTONE, Blocks.REDSTONE_ORE, Items.REDSTONE, DigMode.KEEP);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void lapisIsNotDugFarOverTheNumber(GameTestHelper helper) {
        gives(helper, 150, LAPIS, Blocks.LAPIS_ORE, Items.LAPIS_LAZULI, DigMode.KEEP);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void redstoneWithFortuneIsNotDugFarOverTheNumber(GameTestHelper helper) {
        gives(helper, 160, REDSTONE, Blocks.REDSTONE_ORE, Items.REDSTONE, DigMode.FORTUNE);
    }

    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void lapisWithFortuneIsNotDugFarOverTheNumber(GameTestHelper helper) {
        gives(helper, 170, LAPIS, Blocks.LAPIS_ORE, Items.LAPIS_LAZULI, DigMode.FORTUNE);
    }

    private static void gives(GameTestHelper helper, int number, String kind, Block ore, Item item, DigMode mode) {
        Camp camp = camp(helper, number, 2);
        var ledger = ResearchLedger.get(camp.level.getServer());
        for (ResearchNode node : List.of(ResearchNode.FORTUNE_1, ResearchNode.FORTUNE_2, ResearchNode.FORTUNE_3)) {
            ledger.finish(camp.id, node);
        }
        if (mode == DigMode.FORTUNE) {
            Swarm swarm = camp.port.swarm();
            for (int i = 0; i < 2; i++) {
                swarm = swarm.withModules(i, WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(ModItems.FORTUNE_MODULE_3.get())));
            }
            camp.port.setSwarm(swarm);
        }
        vein(camp, ore);
        survey(camp, 2);
        // Without a thought for what one block gives, all twelve blocks would go.
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, kind) == VEIN, "Not on the map"))
                .thenExecute(() -> camp.check(order(camp, camp.at, mode, Map.of(kind, 20)) && order(camp).mode() == mode, "No order"))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    long dug = VEIN - left(camp, ore);
                    int got = chest(camp, camp.at.pos()).countItem(item);
                    camp.check(got >= 20 && dug <= 8, "Dug " + dug + " and got " + got);
                    over(camp);
                })
                .thenSucceed();
    }

    /** The power goes while it mines, down to less than one block costs its wrights. It says so, and goes on by itself. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderWithoutPowerSaysSoAndGoesOn(GameTestHelper helper) {
        Camp camp = camp(helper, 13, 1);
        vein(camp);
        survey(camp, 2);
        int block = com.wrights.WrightsConfig.digEnergy(DigMode.KEEP, 1);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> {
                    var parts = camp.port.swarm().units().getFirst().parts();
                    int cost = com.wrights.drone.WrightTier.energyCost(block, parts.rotor(), parts.fabricator(), parts.core());
                    camp.power(cost - 1);
                    start(camp, 5);
                    camp.check(jobs(camp).isEmpty() && order(camp).state() == State.NO_POWER && order(camp).power() == cost, "It says " + order(camp).state() + ", " + order(camp).power() + " and not " + cost);
                    camp.power(1_000_000);
                })
                .thenWaitUntil(() -> camp.check(!jobs(camp).isEmpty(), "No job"))
                .thenExecute(() -> camp.power(0))
                .thenWaitUntil(() -> says(camp, State.NO_POWER))
                .thenExecute(() -> camp.power(1_000_000))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> over(camp))
                .thenSucceed();
    }

    /** The jobs come one chunk at a time. An order that ends or changes before the last one takes the first ones with it. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderKnowsItsJobsFromTheFirstOne(GameTestHelper helper) {
        Camp camp = camp(helper, 12, 1);
        camp.around(1).forEach(chunk -> {
            for (int i = 0; i < 3; i++) {
                camp.level.setBlockAndUpdate(chunk.getBlockAt(4 + i, 60, 8), Blocks.IRON_ORE.defaultBlockState());
                camp.level.setBlockAndUpdate(chunk.getBlockAt(4 + i, 70, 8), Blocks.GOLD_ORE.defaultBlockState());
            }
        });
        survey(camp, 2);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.around(1).stream().allMatch(chunk -> camp.count(chunk, IRON) == 3), "Not on the map"))
                .thenExecute(() -> start(camp, 500))
                .thenWaitUntil(() -> camp.check(!jobs(camp).isEmpty(), "No job"))
                .thenExecute(() -> {
                    camp.check(OreDig.busy(camp.at), "All the jobs came at once");
                    camp.check(jobs(camp).stream().allMatch(job -> OreOrders.started(camp.level.getServer(), job.id())), "The order does not know its first job");
                    camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(GOLD, 500)), "The order was not changed");
                    camp.check(jobs(camp).isEmpty(), "Jobs for iron go on, and gold is wanted now");
                })
                .thenWaitUntil(() -> camp.check(!jobs(camp).isEmpty(), "No job for gold"))
                .thenExecute(() -> {
                    camp.check(OreDig.busy(camp.at), "All the jobs for gold came at once");
                    camp.check(com.wrights.ore.RichFind.wanted(camp.player, camp.at).equals(java.util.Set.of(GOLD)), "A big vein of what is ordered does not count");
                    camp.check(order(camp, camp.at, DigMode.KEEP, Map.of()), "The order did not end");
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    camp.check(jobs(camp).isEmpty(), "Jobs go on after the order has ended");
                    over(camp);
                })
                .thenSucceed();
    }

    /** Orbs that nobody is near to pick up only cost the server time. With a player close by they fall as always. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderLeavesNoOrbsWhereNobodyIs(GameTestHelper helper) {
        Camp camp = camp(helper, 11, 2);
        for (int i = 0; i < VEIN; i++) {
            camp.level.setBlockAndUpdate(vein(camp, i).below(60), Blocks.REDSTONE_ORE.defaultBlockState());
        }
        survey(camp, 2);
        var near = new net.minecraft.world.phys.AABB(vein(camp, 0).below(60)).inflate(30);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, REDSTONE) == VEIN, "Not on the map"))
                .thenExecute(() -> camp.check(!camp.player.position().closerThan(vein(camp, 0).below(60).getCenter(), 40), "The player stands by the vein"))
                .thenExecute(() -> camp.check(order(camp, camp.at, DigMode.KEEP, Map.of(REDSTONE, 5)), "No order"))
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(camp.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, near).isEmpty(), "Orbs are left where nobody is");
                    BlockPos stand = vein(camp, 0).below(60).offset(-3, 1, 0);
                    camp.level.setBlockAndUpdate(stand.below(), Blocks.STONE.defaultBlockState());
                    Players.teleport(camp.player, camp.level, stand.getX() + 0.5D, stand.getY(), stand.getZ() + 0.5D, 0, 0);
                    chest(camp, camp.at.pos()).clearContent();
                    camp.player.getInventory().clearOrCountMatchingItems(stack -> stack.is(Items.REDSTONE), -1, camp.player.inventoryMenu.getCraftSlots());
                })
                .thenWaitUntil(() -> camp.check(camp.player.totalExperience > 0
                        || !camp.level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, near).isEmpty(), "No orbs beside the player"))
                .thenExecute(() -> over(camp))
                .thenSucceed();
    }

    /** With an empty map it sends out a survey first, and mines what that finds. When all is gone it says so. */
    @GameTest(template = "test_empty", timeoutTicks = 6000)
    public static void itLooksForOreAndSaysWhenThereIsNoMore(GameTestHelper helper) {
        Camp camp = camp(helper, 2, 3);
        vein(camp);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp), "Not loaded"))
                .thenExecute(() -> {
                    start(camp, VEIN + 5);
                    says(camp, State.SURVEYING);
                })
                .thenWaitUntil(() -> camp.check(stock(camp, camp.at.pos()) >= VEIN, "Stock " + stock(camp, camp.at.pos()) + ", " + order(camp).state()))
                .thenExecute(() -> camp.check(left(camp) == 0, "Left " + left(camp)))
                // The ring of chunks outside those that are loaded has never been looked at.
                .thenWaitUntil(() -> says(camp, State.LAND_AWAY))
                .thenExecute(() -> camp.around(2).forEach(chunk -> camp.hold(chunk, true)))
                .thenWaitUntil(() -> says(camp, State.NO_ORE))
                .thenExecute(() -> {
                    camp.check(order(camp).text().getString().equals("No Iron left in reach."), order(camp).text().getString());
                    camp.around(2).forEach(chunk -> camp.hold(chunk, false));
                    over(camp);
                })
                .thenSucceed();
    }

    /** Review focus 3: saved and loaded in the middle, broken, and put back. Nothing is dug or paid twice. */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void itGoesOnAfterARestartAndWhenThePortIsBack(GameTestHelper helper) {
        Camp camp = camp(helper, 3, 1);
        vein(camp);
        survey(camp, 2);
        Swarm[] crew = new Swarm[1];
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> start(camp, 8))
                .thenWaitUntil(() -> camp.check(jobs(camp).size() == 1 && stock(camp, camp.at.pos()) >= 1, "Not in the middle"))
                .thenExecute(() -> {
                    var book = OreOrders.get(camp.level.getServer());
                    CompoundTag saved = book.save(new CompoundTag(), camp.level.registryAccess());
                    book.restore(saved, camp.at);
                    camp.check(order(camp).wants().equals(Map.of(IRON, 8)) && order(camp).mode() == DigMode.KEEP, "It is another order");
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    camp.check(jobs(camp).size() <= 1, "It started the job twice");
                    crew[0] = camp.port.swarm();
                    camp.port.setSwarm(Swarm.EMPTY);
                    camp.level.removeBlock(camp.at.pos(), false);
                })
                .thenIdle(60)
                .thenExecute(() -> {
                    camp.check(order(camp) != null && jobs(camp).size() <= 1, "The order is gone, or it made more jobs");
                    camp.level.setBlockAndUpdate(camp.at.pos(), ModBlocks.WRIGHTPORT.get().defaultBlockState());
                    var port = (WrightportBlockEntity) camp.level.getBlockEntity(camp.at.pos());
                    port.assignOwner(camp.id, "Orders");
                    port.setSupplyChest(chestAt(camp.at.pos()));
                    port.setSwarm(crew[0]);
                    port.energyStorage().loadAmount(1_000_000);
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 8 && left(camp) == VEIN - 8, "Stock " + stock(camp, camp.at.pos()) + ", left " + left(camp));
                    over(camp);
                })
                .thenSucceed();
    }

    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void whenItWaitsItSaysWhy(GameTestHelper helper) {
        Camp camp = camp(helper, 4, 1);
        vein(camp);
        survey(camp, 2);
        Swarm crew = camp.port.swarm();
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> {
                    camp.level.removeBlock(chestAt(camp.at.pos()), false);
                    start(camp, 4);
                    says(camp, State.NO_CHEST);
                    camp.level.setBlockAndUpdate(chestAt(camp.at.pos()), Blocks.CHEST.defaultBlockState());
                    camp.port.setSupplyChest(chestAt(camp.at.pos()));
                    for (int i = 0; i < 27; i++) {
                        chest(camp, camp.at.pos()).setItem(i, new ItemStack(Items.DIRT));
                    }
                })
                .thenWaitUntil(() -> says(camp, State.FULL))
                .thenExecute(() -> {
                    camp.check(jobs(camp).isEmpty() && order(camp).text().getString().equals("Waiting: the chest is full."), "It digs with a full chest");
                    camp.port.setSwarm(Swarm.EMPTY);
                    chest(camp, camp.at.pos()).clearContent();
                })
                .thenWaitUntil(() -> says(camp, State.BUSY))
                .thenExecute(() -> {
                    camp.power(0);
                    camp.port.setSwarm(crew);
                })
                .thenWaitUntil(() -> says(camp, State.NO_POWER))
                .thenExecute(() -> {
                    camp.check(order(camp).text().getString().startsWith("Waiting: needs ") && order(camp).text().getString().contains("FE"), order(camp).text().getString());
                    camp.check(left(camp) == VEIN, "It digs without power");
                    camp.power(1_000_000);
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 4, "Stock " + stock(camp, camp.at.pos()));
                    over(camp);
                })
                .thenSucceed();
    }

    /** Review focus 4: two ports with an order for the same vein. Each block goes to one of them, and both are filled. */
    @GameTest(template = "test_empty", timeoutTicks = 4800)
    public static void twoPortsWantTheSameVein(GameTestHelper helper) {
        Camp camp = camp(helper, 5, 1);
        vein(camp);
        survey(camp, 2);
        BlockPos at = camp.at.pos().east(4);
        camp.level.setBlockAndUpdate(at, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        camp.level.setBlockAndUpdate(chestAt(at), Blocks.CHEST.defaultBlockState());
        var port = (WrightportBlockEntity) camp.level.getBlockEntity(at);
        port.assignOwner(camp.id, "Orders");
        port.setSupplyChest(chestAt(at));
        port.setSwarm(Swarm.EMPTY.addUnit(new com.wrights.drone.Loadout(5, 5, 5, 5), ""));
        port.energyStorage().loadAmount(1_000_000);
        GlobalPos other = GlobalPos.of(camp.level.dimension(), at);
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> {
                    start(camp, 5);
                    camp.check(order(camp, other, DigMode.KEEP, Map.of(IRON, 5)), "The other port takes no order");
                })
                .thenWaitUntil(() -> camp.check(chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) == 5 && chest(camp, at).countItem(Items.RAW_IRON) == 5,
                        "They have " + chest(camp, camp.at.pos()).countItem(Items.RAW_IRON) + " and " + chest(camp, at).countItem(Items.RAW_IRON) + ", left " + left(camp)))
                .thenIdle(60)
                .thenExecute(() -> {
                    camp.check(left(camp) == VEIN - 10, "Left " + left(camp));
                    order(camp, other, DigMode.KEEP, Map.of());
                    camp.level.removeBlock(at, false);
                    over(camp);
                })
                .thenSucceed();
    }

    /** What a client may ask for. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void anOrderIsOnlyForWhatThePlayerMay(GameTestHelper helper) {
        Camp camp = camp(helper, 6, 1);
        helper.startSequence().thenWaitUntil(() -> camp.check(awake(camp), "Not loaded")).thenExecute(() -> onlyWhatThePlayerMay(camp)).thenSucceed();
    }

    private static void onlyWhatThePlayerMay(Camp camp) {
        camp.check(!order(camp, camp.at, DigMode.KEEP, Map.of(DIAMOND, 5)) && order(camp) == null, "An order for what has no name");
        Map<String, Integer> many = new LinkedHashMap<>();
        for (String kind : List.of(IRON, GOLD, "c:ores/copper")) {
            many.put(kind, Integer.MAX_VALUE);
        }
        camp.check(order(camp, camp.at, DigMode.VOID, many) && order(camp).wants().equals(Map.of(IRON, OreOrder.MOST, GOLD, OreOrder.MOST)), "The lens lets two in: " + order(camp).wants());
        camp.check(order(camp).mode() == DigMode.KEEP, "It throws the ore away");
        var view = OreBoard.view(camp.player, java.util.Optional.of(camp.at), DigMode.KEEP);
        camp.check(view.order().isPresent() && view.order().get().wants().size() == 2, "The page does not show it");
        // The lens is gone: it waits, and says which thing is missing.
        ResearchLedger.get(camp.level.getServer()).takeLenses(camp.id);
        OreOrders.get(camp.level.getServer()).step(camp.player, order(camp));
        says(camp, State.NO_LENS);
        camp.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        camp.check(!order(camp, camp.at, DigMode.KEEP, Map.of()) && order(camp) != null, "Without a controller");
        camp.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
        camp.port.assignOwner(UUID.randomUUID(), "Stranger");
        camp.check(!order(camp, camp.at, DigMode.KEEP, Map.of(IRON, 1)), "For the port of a stranger");
        camp.port.assignOwner(camp.id, "Orders");
        over(camp);
    }

    /** Review focus 6: an ore of a mod that is gone is dropped, and the rest of the order goes on. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void anOreThatIsGoneIsDropped(GameTestHelper helper) {
        Camp camp = camp(helper, 7, 1);
        helper.startSequence().thenWaitUntil(() -> camp.check(awake(camp), "Not loaded")).thenExecute(() -> goneIsDropped(camp)).thenSucceed();
    }

    private static void goneIsDropped(Camp camp) {
        start(camp, 5);
        var book = OreOrders.get(camp.level.getServer());
        CompoundTag saved = book.save(new CompoundTag(), camp.level.registryAccess());
        for (var each : Nbt.getList(saved, "orders", 10)) {
            CompoundTag gone = new CompoundTag();
            gone.putString("kind", "gonemod:odd_ore");
            gone.putInt("count", 9);
            Nbt.getList(((CompoundTag) each), "wants", 10).add(gone);
        }
        book.restore(saved, camp.at);
        camp.check(order(camp).wants().size() == 2, "Not in the order");
        book.step(camp.player, order(camp));
        camp.check(order(camp).wants().equals(Map.of(IRON, 5)), "It has " + order(camp).wants());
        over(camp);
    }

    /** What counts as stock: ore blocks, raw iron and ingots, and nine nuggets for one. */
    @GameTest(template = "test_empty")
    public static void theStockIsCountedInWholeOres(GameTestHelper helper) {
        Camp camp = camp(helper, 8, 1);
        Container chest = chest(camp, camp.at.pos());
        Item[] items = {Items.IRON_ORE, Items.DEEPSLATE_IRON_ORE, Items.RAW_IRON, Items.IRON_INGOT, Items.IRON_NUGGET, Items.GOLD_NUGGET, Items.RAW_GOLD, Items.DIAMOND, Items.REDSTONE, Items.COAL, Items.COBBLESTONE};
        for (int i = 0; i < items.length; i++) {
            chest.setItem(i, new ItemStack(items[i], 20));
        }
        camp.check(stock(camp, camp.at.pos()) == 80, "Iron: " + stock(camp, camp.at.pos()));
        camp.check(OreStock.count(camp.player, camp.level, camp.at.pos(), GOLD) == 22, "Gold with 20 nuggets: " + OreStock.count(camp.player, camp.level, camp.at.pos(), GOLD));
        for (String kind : List.of(DIAMOND, "c:ores/redstone", "c:ores/coal")) {
            camp.check(OreStock.count(camp.player, camp.level, camp.at.pos(), kind) == 20, kind + ": " + OreStock.count(camp.player, camp.level, camp.at.pos(), kind));
        }
        over(camp);
        helper.succeed();
    }

    /** What lies in a connected AE2 or Refined Storage counts too. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aDigitalStorageCounts(GameTestHelper helper) {
        Camp camp = camp(helper, 9, 1);
        BlockPos at = camp.at.pos().above(6);
        boolean ae = com.wrights.storage.DigitalNetworks.ae2Loaded();
        boolean rs = com.wrights.storage.DigitalNetworks.rsLoaded();
        if (ae) {
            WrightsGameTests.aeStorage(helper, at);
        } else if (rs) {
            WrightsGameTests.rsStorage(helper, at);
        }
        DigitalLink link = ae || rs ? new DigitalLink(ae ? DigitalLink.Kind.AE2 : DigitalLink.Kind.RS, GlobalPos.of(camp.level.dimension(), at)) : null;
        helper.runAfterDelay(60, () -> {
            chest(camp, camp.at.pos()).setItem(0, new ItemStack(Items.RAW_IRON, 10));
            if (link != null) {
                SchematicLibrary.get(camp.level.getServer()).setDigital(camp.id, link);
                camp.check(com.wrights.storage.DigitalNetworks.insert(camp.player, camp.level, link, new ItemStack(Items.RAW_IRON, 30)) == 30, "It does not take iron");
            }
            helper.runAfterDelay(20, () -> {
                camp.check(stock(camp, camp.at.pos()) == 10, "Only the bound chest counts, and the stock is " + stock(camp, camp.at.pos()));
                camp.port.setStorage(com.wrights.logistics.PortStorage.Choice.ALL);
                camp.check(stock(camp, camp.at.pos()) == (link == null ? 10 : 40), "Stock " + stock(camp, camp.at.pos()));
                camp.port.setStorage(com.wrights.logistics.PortStorage.Choice.DIGITAL);
                camp.check(stock(camp, camp.at.pos()) == (link == null ? 0 : 30), "Stock in the network " + stock(camp, camp.at.pos()));
                over(camp);
                helper.succeed();
            });
        });
    }

    private static com.wrights.network.RoutinePayloads.OrdersView control(Camp camp, ServerPlayer player, int action) {
        OreBoard.control(player, new com.wrights.network.RoutinePayloads.OrdersControl(List.of(camp.at), action));
        return OreBoard.orders(player);
    }

    /** Paused from the list the order starts nothing and its wrights leave. Resumed it gets the same number, and not one more. */
    @GameTest(template = "test_empty", timeoutTicks = 3600)
    public static void anOrderIsPausedAndGoesOn(GameTestHelper helper) {
        Camp camp = camp(helper, 190, 2);
        vein(camp);
        survey(camp, 2);
        long[] left = {0};
        helper.startSequence()
                .thenWaitUntil(() -> camp.check(awake(camp) && camp.count(camp.middle, IRON) == VEIN, "Not on the map"))
                .thenExecute(() -> {
                    camp.check(OreBoard.orders(camp.player).orders().isEmpty() && OreBoard.orders(camp.player).free().filter(camp.at::equals).isPresent(), "The list is not empty");
                    start(camp, 5);
                })
                .thenWaitUntil(() -> camp.check(jobs(camp).stream().anyMatch(BuildJob::hasCrew), "Nobody digs"))
                .thenExecute(() -> {
                    ServerPlayer other = net.neoforged.neoforge.common.util.FakePlayerFactory.get(camp.level, new GameProfile(UUID.randomUUID(), "Neighbour"));
                    other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CONTROLLER.get()));
                    camp.check(control(camp, other, com.wrights.network.RoutinePayloads.OrdersControl.END).orders().isEmpty() && order(camp) != null && !order(camp).paused(), "Another player changed it");
                    var view = control(camp, camp.player, com.wrights.network.RoutinePayloads.OrdersControl.PAUSE);
                    camp.check(view.orders().size() == 1 && view.orders().getFirst().paused() && view.orders().getFirst().there() && view.free().isEmpty(), "The list says something else");
                    camp.check(jobs(camp).stream().allMatch(BuildJob::paused), "Its jobs go on");
                    var book = OreOrders.get(camp.level.getServer());
                    book.restore(book.save(new CompoundTag(), camp.level.registryAccess()), camp.at);
                    camp.check(order(camp).paused(), "The pause was not saved");
                })
                .thenIdle(60)
                .thenExecute(() -> left[0] = left(camp))
                .thenIdle(200)
                .thenExecute(() -> {
                    camp.check(left(camp) == left[0], "It digs while it is paused");
                    control(camp, camp.player, com.wrights.network.RoutinePayloads.OrdersControl.RESUME);
                    camp.check(!order(camp).paused(), "It is still paused");
                })
                .thenWaitUntil(() -> says(camp, State.DONE))
                .thenExecute(() -> {
                    camp.check(stock(camp, camp.at.pos()) == 5 && left(camp) == VEIN - 5, "Stock " + stock(camp, camp.at.pos()) + ", left " + left(camp));
                    camp.check(control(camp, camp.player, com.wrights.network.RoutinePayloads.OrdersControl.END).orders().isEmpty() && order(camp) == null, "It does not end");
                    over(camp);
                })
                .thenSucceed();
    }
}
