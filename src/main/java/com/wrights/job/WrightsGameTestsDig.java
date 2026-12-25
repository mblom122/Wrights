package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsConfig;
import com.wrights.WrightsMod;
import net.neoforged.neoforge.registries.DeferredItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import com.wrights.drone.WrightModules;
import com.wrights.drone.ModuleSlot;
import com.wrights.item.WrightModuleItem;
import com.wrights.item.WrightItem;
import com.wrights.item.ModItems;
import com.wrights.dig.DigGear;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.dig.DigCracks;
import com.wrights.dig.DigMode;
import com.wrights.drone.Loadout;
import com.wrights.drone.Swarm;
import com.wrights.drone.WrightTier;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;

/** Digging jobs from the port and back: the time they take, what they cost and what comes out. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsDig {
    private WrightsGameTestsDig() {
    }

    private static ItemStack tier(int tier) {
        return WrightItem.tierStack(tier);
    }

    private static ItemStack with(int tier, DeferredItem<WrightModuleItem> module) {
        ItemStack wright = tier(tier);
        WrightModules.NONE.with(ModuleSlot.MINING, new ItemStack(module.get())).write(wright);
        return wright;
    }

    /** A wright with a pickaxe of its own, and that module. */
    private static ItemStack withTool(GameTestHelper helper, int tier, DeferredItem<WrightModuleItem> module, ResourceKey<Enchantment> enchantment, int level) {
        ItemStack wright = with(tier, module);
        ItemStack pickaxe = new ItemStack(Items.WOODEN_PICKAXE);
        pickaxe.enchant(helper.getLevel().registryAccess().holderOrThrow(enchantment), level);
        WrightModules.of(wright).with(ModuleSlot.TOOL, pickaxe).write(wright);
        return wright;
    }

    @GameTest(template = "test_empty")
    public static void aModuleOpensItsOwnWayOfDigging(GameTestHelper helper) {
        WrightModules fortune = WrightModules.of(with(1, ModItems.FORTUNE_MODULE_2));
        helper.assertTrue(DigGear.level(fortune, DigMode.FORTUNE) == 2 && DigGear.level(fortune, DigMode.SILK) == 0, "Fortune II");
        WrightModules silk = WrightModules.of(with(1, ModItems.SILK_TOUCH_MODULE));
        helper.assertTrue(DigGear.level(silk, DigMode.SILK) == 1 && DigGear.level(silk, DigMode.FORTUNE) == 0, "Silk Touch");
        helper.assertTrue(DigGear.level(WrightModules.NONE, DigMode.FORTUNE) == 0, "Nothing");
        helper.succeed();
    }

    /** The pickaxe's level is used as it is, also over III, and in place of the module. */
    @GameTest(template = "test_empty")
    public static void anOwnPickaxeCountsBeforeTheModule(GameTestHelper helper) {
        WrightModules ten = WrightModules.of(withTool(helper, 1, ModItems.SILK_TOUCH_MODULE, Enchantments.FORTUNE, 10));
        helper.assertTrue(DigGear.level(ten, DigMode.FORTUNE) == 10 && DigGear.level(ten, DigMode.SILK) == 0, "Fortune X");
        WrightModules plain = WrightModules.of(withTool(helper, 1, ModItems.FORTUNE_MODULE_1, Enchantments.EFFICIENCY, 5));
        helper.assertTrue(DigGear.level(plain, DigMode.FORTUNE) == 1, "A pickaxe with neither leaves the module");
        helper.succeed();
    }

    /** A row of blocks high above the test's own floor, a port with a chest and power, and a player who owns them. */
    private static final class Site {
        private final GameTestHelper helper;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos first;
        private final BlockPos last;
        private final WrightportBlockEntity port;
        private final ChestBlockEntity chest;
        private final List<Schematic.Entry> entries = new ArrayList<>();
        private BuildJob job;
        private int charge;

        private final net.minecraft.core.Direction along;

        /** The blocks stand on each other, which is work for one wright at a time. */
        Site(GameTestHelper helper, int charge, List<ItemStack> crew, Block... blocks) {
            this(helper, charge, crew, net.minecraft.core.Direction.UP, blocks);
        }

        Site(GameTestHelper helper, int charge, List<ItemStack> crew, net.minecraft.core.Direction along, Block... blocks) {
            this.along = along;
            this.helper = helper;
            this.level = helper.getLevel();
            this.charge = charge;
            this.player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Digger"));
            this.first = helper.absolutePos(new BlockPos(0, 30, 0));
            this.last = first.relative(along, blocks.length - 1);
            player.moveTo(first.getX() + 0.5, first.getY(), first.getZ() + 2.5);
            // On the side that lies in the same chunk. The test wakes no other, and in one that sleeps a wright hangs still in the air.
            BlockPos home = (first.getZ() & 15) < 13 ? first.south(3) : first.north(3);
            level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
            level.setBlockAndUpdate(home.east(2), Blocks.CHEST.defaultBlockState());
            port = (WrightportBlockEntity) level.getBlockEntity(home);
            chest = (ChestBlockEntity) level.getBlockEntity(home.east(2));
            port.assignOwner(player.getUUID(), "Digger");
            port.setSupplyChest(chest.getBlockPos());
            port.refundEnergy(charge);
            Swarm swarm = Swarm.EMPTY;
            for (ItemStack wright : crew) {
                swarm = swarm.addWright(wright, null);
            }
            port.setSwarm(swarm);
            for (int i = 0; i < blocks.length; i++) {
                level.setBlockAndUpdate(first.relative(along, i), blocks[i].defaultBlockState());
                entries.add(new Schematic.Entry((short) (i * along.getStepX()), (short) (i * along.getStepY()), (short) 0, blocks[i].defaultBlockState(), false));
            }
        }

        Schematic schematic() {
            return new Schematic(UUID.randomUUID(), "Mine - Quarry", last.getX() - first.getX() + 1, last.getY() - first.getY() + 1, 1, entries, first, last,
                    level.dimension().location().toString(), 0, 0, 0, true);
        }

        boolean start(DigMode mode) {
            return start(mode, false);
        }

        boolean start(DigMode mode, boolean queue) {
            boolean ok = JobManager.startMine(player, schematic(), first, true, mode, "Mine - Quarry", 0, queue);
            job = SchematicLibrary.get(level.getServer()).jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElse(null);
            return ok;
        }

        /** Works on the job each tick, and then looks. Jobs only run for players who are on the server's list. */
        void run(Runnable look) {
            helper.onEachTick(() -> {
                if (!job.finished()) {
                    WrightsGameTestsMeasure.online(player, true);
                    try {
                        JobManager.tickPaste(level.getServer(), SchematicLibrary.get(level.getServer()), job);
                    } finally {
                        WrightsGameTestsMeasure.online(player, false);
                    }
                }
                look.run();
            });
        }

        boolean digging() {
            return job.hands().stream().anyMatch(hand -> !hand.digs.cells().isEmpty());
        }

        int paid() {
            return charge - port.energyStored();
        }

        int got(Item item) {
            return chest.countItem(item);
        }

        long cracks() {
            return DigCracks.count(level, first, last);
        }

        boolean is(int index, Block block) {
            return level.getBlockState(first.relative(along, index)).is(block);
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }

        void done(Consumer<Site> look) {
            run(() -> {
                if (job.finished()) {
                    look.accept(this);
                    check(cracks() == 0, "Cracks were left behind");
                    helper.succeed();
                }
            });
        }
    }

    private static int price(int base, int tier) {
        return WrightTier.energyCost(base, tier, tier, tier);
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void stoneTakesTwelveTicksAndIsPaidWhenItBreaks(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        helper.assertTrue(site.start(DigMode.KEEP), "The job did not start");
        long[] began = {-1};
        site.run(() -> {
            long now = site.level.getGameTime();
            if (began[0] < 0 && site.digging()) {
                began[0] = now;
            }
            if (began[0] >= 0 && now < began[0] + 12) {
                site.check(site.is(0, Blocks.STONE) && site.paid() == 0, "Broken or paid for after " + (now - began[0]) + " ticks");
                site.check(site.cracks() == 1, "No cracks");
            } else if (began[0] >= 0) {
                site.check(site.is(0, Blocks.AIR) && site.job.placed() == 1, "Not broken after 12 ticks");
                site.check(site.paid() == price(200, 1) && site.got(Items.COBBLESTONE) == 1, "Paid " + site.paid());
                site.check(site.cracks() == 0, "Cracks were left behind");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void apexAndVoidTakeNoTime(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.OBSIDIAN, Blocks.STONE);
        helper.assertTrue(site.start(DigMode.VOID), "The job did not start");
        site.run(() -> {
            site.check(!site.digging() && site.cracks() == 0, "Void took its time");
            if (site.job.finished()) {
                site.check(site.is(0, Blocks.AIR) && site.is(1, Blocks.AIR) && site.chest.isEmpty(), "Void left something");
                site.check(site.paid() == 2 * price(100, 1), "Paid " + site.paid());
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aBlockSomeoneElseTookIsNotPaid(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        site.start(DigMode.KEEP);
        site.run(() -> {
            if (site.digging() && site.is(0, Blocks.STONE)) {
                site.level.setBlockAndUpdate(site.first, Blocks.AIR.defaultBlockState());
            } else if (site.job.finished()) {
                site.check(site.paid() == 0 && site.chest.isEmpty() && site.cracks() == 0, "Paid " + site.paid());
                helper.succeed();
            }
        });
    }

    /** Dirt instead of stone in the middle of it: the dirt takes its own time from the start. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSwappedBlockIsStartedOver(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        site.start(DigMode.KEEP);
        long[] swapped = {-1};
        site.run(() -> {
            long now = site.level.getGameTime();
            if (swapped[0] < 0 && site.digging() && site.job.hands().getFirst().digs.cells().values().iterator().next().start() <= now - 8) {
                site.level.setBlockAndUpdate(site.first, Blocks.DIRT.defaultBlockState());
                swapped[0] = now;
            }
            if (swapped[0] >= 0 && site.is(0, Blocks.AIR)) {
                site.check(now - swapped[0] >= 4, "The dirt took " + (now - swapped[0]) + " ticks");
                site.check(site.got(Items.DIRT) == 1 && site.paid() == price(200, 1), "Wrong drops or price");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSavedJobStartsItsBlocksOver(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(with(WrightTier.SCOUT, ModItems.FORTUNE_MODULE_1)), Blocks.STONE);
        site.start(DigMode.FORTUNE);
        boolean[] saved = {false};
        site.run(() -> {
            if (!saved[0] && site.digging()) {
                saved[0] = true;
                var access = site.level.registryAccess();
                var loaded = BuildJob.load(site.job.save(access), BuiltInRegistries.BLOCK.asLookup(), access);
                site.check(loaded.digMode() == DigMode.FORTUNE && loaded.hands().getFirst().digs.cells().isEmpty(), "Started blocks were saved");
                site.check(loaded.hands().getFirst().modules().has(ModItems.FORTUNE_MODULE_1.get()), "The module was lost");
                site.check(site.paid() == 0, "Paid before it broke");
                site.check(site.job.digs(site.job.hands().getFirst()), "The port does not hear that it digs");
                loaded.setMining(false);
                site.check(!loaded.digs(loaded.hands().getFirst()) && !loaded.digs(null), "One that builds is said to dig");
            } else if (site.job.finished()) {
                site.check(saved[0] && site.paid() == price(500, 1), "Paid " + site.paid());
                helper.succeed();
            }
        });
    }

    /** After a pause nothing is left of the work, and nothing breaks at once when it goes on. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aPauseDropsTheCracks(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        site.start(DigMode.KEEP);
        long[] paused = {-1, -1};
        site.run(() -> {
            long now = site.level.getGameTime();
            if (paused[0] < 0 && site.digging()) {
                paused[0] = now;
                site.job.setPaused(true);
            } else if (paused[0] >= 0 && paused[1] < 0 && now >= paused[0] + 30) {
                site.check(site.cracks() == 0 && site.is(0, Blocks.STONE), "Cracks stayed through the pause");
                site.job.setPaused(false);
                paused[1] = now;
            } else if (paused[1] >= 0 && site.is(0, Blocks.AIR)) {
                site.check(now - paused[1] >= 12, "Broke " + (now - paused[1]) + " ticks after the pause");
                helper.succeed();
            }
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void whatIsTooHardIsLeftStanding(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.OBSIDIAN, Blocks.STONE, Blocks.DIAMOND_ORE);
        site.start(DigMode.KEEP);
        site.done(it -> {
            it.check(it.is(0, Blocks.OBSIDIAN) && it.is(1, Blocks.AIR) && it.is(2, Blocks.DIAMOND_ORE), "The wrong blocks are left");
            it.check(it.job.tooHard() == 2 && it.job.placed() == 1, it.job.tooHard() + " too hard");
            it.check(it.paid() == price(200, 1), "Paid " + it.paid());
        });
    }

    /**
     * Every way of keeping the blocks, with every tier: what needs a diamond pickaxe is for Vector and better, and is
     * left standing by the others, also by one with a pickaxe of its own.
     */
    @net.minecraft.gametest.framework.GameTestGenerator
    public static java.util.Collection<net.minecraft.gametest.framework.TestFunction> whatNeedsADiamondPickaxe() {
        List<net.minecraft.gametest.framework.TestFunction> tests = new ArrayList<>();
        for (String way : new String[] {"keep", "fortune", "silk", "tool"}) {
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                int level = tier;
                tests.add(new net.minecraft.gametest.framework.TestFunction("defaultBatch", "diamond_needed_" + way + "_" + tier, WrightsMod.MOD_ID + ":test_empty",
                        900, 0L, true, helper -> diamondNeeded(helper, way, level)));
            }
        }
        return tests;
    }

    private static void diamondNeeded(GameTestHelper helper, String way, int tier) {
        ItemStack wright = switch (way) {
            case "fortune" -> with(tier, ModItems.FORTUNE_MODULE_1);
            case "silk" -> with(tier, ModItems.SILK_TOUCH_MODULE);
            case "tool" -> withTool(helper, tier, ModItems.FORTUNE_MODULE_1, Enchantments.SILK_TOUCH, 1);
            default -> tier(tier);
        };
        List<Block> hard = new ArrayList<>(List.of(Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN, Blocks.ANCIENT_DEBRIS));
        // One from another mod, when some mod there has it.
        BuiltInRegistries.BLOCK.stream().filter(block -> !BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("minecraft"))
                .filter(block -> block.defaultBlockState().is(net.minecraft.tags.BlockTags.NEEDS_DIAMOND_TOOL) && block.defaultBlockState().requiresCorrectToolForDrops())
                .filter(block -> !block.defaultBlockState().hasBlockEntity() && block.defaultBlockState().getDestroySpeed(helper.getLevel(), BlockPos.ZERO) > 0
                        && block.defaultBlockState().isCollisionShapeFullBlock(helper.getLevel(), BlockPos.ZERO))
                .findFirst().ifPresent(hard::add);
        int many = hard.size();
        hard.add(Blocks.STONE);
        var site = new Site(helper, 1_000_000, List.of(wright), hard.toArray(Block[]::new));
        helper.assertTrue(site.start(way.equals("tool") ? DigMode.SILK : DigMode.byId(way)), "The job did not start");
        boolean takes = tier >= WrightTier.VECTOR;
        site.run(() -> {
            if (!takes) {
                site.check(site.job.hands().stream().flatMap(hand -> hand.digs.cells().values().stream()).allMatch(cell -> cell.state().is(Blocks.STONE)), "It digs what is too hard for it");
            }
            if (!site.job.finished()) {
                return;
            }
            for (int i = 0; i < many; i++) {
                site.check(site.is(i, takes ? Blocks.AIR : hard.get(i)), hard.get(i) + (takes ? " stands" : " is gone"));
            }
            site.check(site.is(many, Blocks.AIR) && site.job.tooHard() == (takes ? 0 : many), site.job.tooHard() + " too hard");
            helper.succeed();
        });
    }

    /** Only the one that can take it goes to it. The other does the rest, and is never set on the hard ones. */
    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aScoutGoesOnWithTheRestBesideAVector(GameTestHelper helper) {
        var site = new Site(helper, 1_000_000, List.of(tier(WrightTier.SCOUT), tier(WrightTier.VECTOR)), net.minecraft.core.Direction.EAST,
                Blocks.OBSIDIAN, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.STONE, Blocks.OBSIDIAN);
        site.start(DigMode.KEEP);
        site.run(() -> {
            for (var hand : site.job.hands()) {
                site.check(hand.fabricator >= WrightTier.VECTOR || hand.digs.cells().values().stream().noneMatch(cell -> cell.state().is(Blocks.OBSIDIAN)), "The Scout digs obsidian");
            }
            if (site.job.finished()) {
                site.check(site.got(Items.OBSIDIAN) == 2 && site.got(Items.COBBLESTONE) == 7, site.got(Items.OBSIDIAN) + " obsidian");
                helper.succeed();
            }
        });
    }

    /** Nothing but what nobody there can take: it does not start, and the player hears which wright it needs. */
    @GameTest(template = "test_empty")
    public static void aJobNobodyCanDigDoesNotStart(GameTestHelper helper) {
        for (boolean queue : new boolean[] {false, true}) {
            var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT), tier(WrightTier.RANGER)), Blocks.OBSIDIAN, Blocks.OBSIDIAN);
            helper.assertTrue(!site.start(DigMode.KEEP, queue) && site.job == null, "It started, or waits for ever");
            helper.assertTrue(reads(new HardBlocks(site.entries).word(WrightTier.RANGER), "message.wrights.crew_why_weak"), "No reason");
        }
        helper.succeed();
    }

    /** Some of it is too hard: the rest is done, and both the start and the end say what stays and whom it needs. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aJobSaysWhatStaysAndWhomItNeeds(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.OBSIDIAN, Blocks.STONE, Blocks.OBSIDIAN);
        helper.assertTrue(site.start(DigMode.KEEP), "The job did not start");
        helper.assertTrue(reads(CrewRoster.note(site.player, SchematicLibrary.get(site.level.getServer()), site.job), "message.wrights.hard_stay"), "Nothing said at the start");
        site.done(it -> {
            it.check(it.is(0, Blocks.OBSIDIAN) && it.is(1, Blocks.AIR) && it.job.tooHard() == 2 && it.job.hardNeeds() == WrightTier.VECTOR, "Needs " + it.job.hardNeeds());
            it.check(JobManager.minedDetail(it.job).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text
                    && text.getKey().equals("hud.wrights.done_mined_hard") && text.getArgs().length == 4, "The end does not say it");
        });
    }

    /** The only one that can dig it left while the job waited. Then it says whom it needs, and does not wait without a word. */
    @GameTest(template = "test_empty")
    public static void aWaitingJobSaysThatItNeedsABetterWright(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.VECTOR)), Blocks.OBSIDIAN, Blocks.OBSIDIAN);
        helper.assertTrue(site.start(DigMode.KEEP), "The job did not start");
        site.job.clearAssigned();
        site.job.setQueued(true);
        site.port.setSwarm(Swarm.EMPTY.addWright(tier(WrightTier.SCOUT), null));
        var why = CrewWhy.of(site.player, SchematicLibrary.get(site.level.getServer()), site.job);
        helper.assertTrue(why != null && why.stop() == CrewWhy.Stop.WEAK && reads(why.text(), "message.wrights.crew_why_weak"), "It says " + why);
        JobManager.stop(site.player, site.job);
        helper.succeed();
    }

    private static boolean reads(net.minecraft.network.chat.Component text, String key) {
        return text != null && text.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words && words.getKey().equals(key);
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aBetterWrightTakesWhatIsTooHardForTheOther(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT), tier(WrightTier.APEX)), net.minecraft.core.Direction.EAST,
                Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN, Blocks.OBSIDIAN);
        site.start(DigMode.KEEP);
        site.done(it -> it.check(it.got(Items.OBSIDIAN) == 6 && it.job.tooHard() == 0, it.got(Items.OBSIDIAN) + " obsidian"));
    }

    /** Room for one wright only: it is the one that gets something out of the blocks, not the first in the port. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void theWrightThatCanDigItIsSent(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT), tier(WrightTier.RANGER), tier(WrightTier.APEX)),
                Blocks.STONE, Blocks.OBSIDIAN, Blocks.STONE);
        site.start(DigMode.KEEP);
        site.check(site.job.hands().size() == 1, site.job.hands().size() + " wrights");
        site.done(it -> it.check(it.got(Items.OBSIDIAN) == 1 && it.job.tooHard() == 0, it.got(Items.OBSIDIAN) + " obsidian"));
    }

    /** A nearer port without a chest has nowhere to put the drops. The wright of the port that has one goes. */
    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void aPortWithoutAChestDoesNotStopTheJob(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        BlockPos home = site.port.getBlockPos();
        BlockPos nearer = new BlockPos(home.getX(), home.getY(), (home.getZ() + site.first.getZ()) / 2);
        site.level.setBlockAndUpdate(nearer, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        var bare = (WrightportBlockEntity) site.level.getBlockEntity(nearer);
        bare.assignOwner(site.player.getUUID(), "Digger");
        bare.refundEnergy(100_000);
        bare.setSwarm(Swarm.EMPTY.addWright(tier(WrightTier.APEX), null));
        site.check(site.start(DigMode.KEEP), "The port without a chest stopped the job");
        site.done(it -> it.check(it.got(Items.COBBLESTONE) == 1, it.got(Items.COBBLESTONE) + " cobblestone"));
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void onlyWrightsWithFortuneGo(GameTestHelper helper) {
        // Two ores in five give nothing extra, and a test world always draws the same row of luck: six in a row do come. Twenty do not.
        Block[] ores = new Block[20];
        java.util.Arrays.fill(ores, Blocks.COAL_ORE);
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.VECTOR), with(WrightTier.RANGER, ModItems.FORTUNE_MODULE_3)), ores);
        site.start(DigMode.FORTUNE);
        helper.assertTrue(site.job.hands().size() == 1 && site.job.hands().getFirst().fabricator == WrightTier.RANGER, "The wrong wrights went");
        site.done(it -> {
            // The price tells the level, whatever the luck.
            it.check(it.paid() == ores.length * price(700, 2), "Paid " + it.paid());
            it.check(it.got(Items.COAL) > ores.length, "Fortune gave " + it.got(Items.COAL) + " coal");
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void silkTouchLeavesTheBlockWhole(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(with(WrightTier.VECTOR, ModItems.SILK_TOUCH_MODULE)), Blocks.COAL_ORE, Blocks.STONE);
        site.start(DigMode.SILK);
        site.done(it -> {
            it.check(it.got(Items.COAL_ORE) == 1 && it.got(Items.STONE) == 1, "Not whole");
            it.check(it.paid() == 2 * price(800, 3), "Paid " + it.paid());
        });
    }

    /** Keep never uses the module, so it costs what Keep costs. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void keepDoesNotUseTheModule(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(with(WrightTier.VECTOR, ModItems.SILK_TOUCH_MODULE)), Blocks.STONE);
        site.start(DigMode.KEEP);
        site.done(it -> it.check(it.got(Items.COBBLESTONE) == 1 && it.paid() == price(200, 3), "The module was used"));
    }

    @GameTest(template = "test_empty")
    public static void withoutAModuleFortuneDoesNotStart(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.APEX)), Blocks.COAL_ORE);
        helper.assertTrue(!site.start(DigMode.FORTUNE) && site.job == null, "It started");
        helper.succeed();
    }

    /** The module is taken out of the wright at home: the job waits, and is not dug without it. */
    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aJobWaitsWhenItsModuleIsTakenOut(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(with(WrightTier.APEX, ModItems.FORTUNE_MODULE_1)), Blocks.COAL_ORE);
        site.start(DigMode.FORTUNE);
        site.port.setSwarm(site.port.swarm().withModules(0, WrightModules.NONE));
        CrewRoster.bindCrewIds(site.player, SchematicLibrary.get(site.level.getServer()));
        site.run(() -> site.check(site.is(0, Blocks.COAL_ORE) && site.paid() == 0, "It was dug without the module"));
        helper.runAfterDelay(100, () -> {
            site.check(!site.job.finished() && (site.job.paused() || site.job.queued()), "The job does not wait");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 600)
    public static void withoutPowerItWaits(GameTestHelper helper) {
        int one = price(200, 1);
        var site = new Site(helper, one + 10, List.of(tier(WrightTier.SCOUT)), Blocks.STONE, Blocks.STONE);
        site.start(DigMode.KEEP);
        int[] waited = {0};
        site.run(() -> {
            if (site.job.waitKind() == BuildJob.WAIT_ENERGY && ++waited[0] == 40) {
                site.check(site.got(Items.COBBLESTONE) == 1 && site.paid() == one, "Dug without power");
                site.check(site.cracks() == 0, "Cracks stayed");
                site.port.refundEnergy(1_000);
                site.charge += 1_000;
            }
            if (site.job.finished()) {
                site.check(waited[0] >= 40 && site.got(Items.COBBLESTONE) == 2 && site.paid() == 2 * one, "Paid " + site.paid());
                helper.succeed();
            }
        });
    }

    /** A job from before there was a choice: at once, with the player's own tool. */
    @GameTest(template = "test_empty")
    public static void anOldJobDigsAsItDid(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Digger"));
        var pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        var job = BuildJob.paste(player.getUUID(), UUID.randomUUID(), level.dimension(), pos, UUID.randomUUID(), 1);
        job.setMining(true);
        job.setMineAny(true);
        job.setMineTool(JobManager.silkTouchPick(level.getServer()));
        var tag = job.save(level.registryAccess());
        helper.assertTrue(!tag.contains("digMode"), "An old job has a mode");
        var old = BuildJob.load(tag, BuiltInRegistries.BLOCK.asLookup(), level.registryAccess());
        var hand = new BuildJob.Hand();
        hand.fabricator = WrightTier.SCOUT;
        helper.assertTrue(old.digMode() == null && !HandDig.takesTime(old, hand), "An old job takes its time");
        player.getInventory().clearContent();
        boolean[] paid = {WrightsConfig.ENERGY.get()};
        WrightsConfig.ENERGY.set(false);
        try {
            CellPlacement.actOne(level, player, old, pos, new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false), true, null);
        } finally {
            WrightsConfig.ENERGY.set(paid[0]);
        }
        helper.assertTrue(player.getInventory().countItem(Items.STONE) == 1, "The player's tool did not count");
        helper.succeed();
    }

    /** The wall of 30 from the test game, with one Scout. */
    private static Site wall(GameTestHelper helper) {
        var site = new Site(helper, 100_000, List.of(tier(WrightTier.SCOUT)), Blocks.STONE);
        site.entries.clear();
        for (BlockPos pos : BlockPos.betweenClosed(site.first, site.first.offset(4, 2, 1))) {
            site.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            BlockPos at = pos.subtract(site.first);
            site.entries.add(new Schematic.Entry((short) at.getX(), (short) at.getY(), (short) at.getZ(), Blocks.STONE.defaultBlockState(), false));
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", 5, 3, 2, site.entries, site.first, site.first.offset(4, 2, 1),
                site.level.dimension().location().toString(), 0, 0, 0, true);
        site.check(JobManager.startMine(site.player, schematic, site.first, true, DigMode.KEEP, "Mine - Quarry", 0), "It did not start");
        site.job = SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()).getFirst();
        return site;
    }

    /** A hole of 5 by 5, two deep, over the port, dug by that crew. */
    private static void flatQuarry(GameTestHelper helper, DigMode mode, int most, int... tiers) {
        var site = new Site(helper, 100_000, java.util.Arrays.stream(tiers).mapToObj(WrightsGameTestsDig::tier).toList(), Blocks.STONE);
        site.level.setBlockAndUpdate(site.first, Blocks.AIR.defaultBlockState());
        site.entries.clear();
        BlockPos from = site.first.above(3);
        BlockPos to = from.offset(4, 1, 4);
        for (int y = 1; y >= 0; y--) {
            for (int x = 0; x < 5; x++) {
                for (int z = 0; z < 5; z++) {
                    site.level.setBlockAndUpdate(from.offset(x, y, z), Blocks.STONE.defaultBlockState());
                    site.entries.add(new Schematic.Entry((short) x, (short) y, (short) z, Blocks.STONE.defaultBlockState(), false));
                }
            }
        }
        Schematic schematic = new Schematic(UUID.randomUUID(), "Mine - Quarry", 5, 2, 5, site.entries, from, to,
                site.level.dimension().location().toString(), 0, 0, 0, true);
        site.check(JobManager.startMine(site.player, schematic, from, true, mode, "Mine - Quarry", tiers.length), "It did not start");
        site.job = SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()).getFirst();
        long began = site.level.getGameTime();
        int price = java.util.Arrays.stream(tiers).distinct().count() == 1 ? 50 * price(mode == DigMode.VOID ? 100 : 200, tiers[0]) : -1;
        site.done(it -> {
            WrightsMod.LOGGER.info("QUARRY 5x2x5 {} crew {}: {} operations, {} ticks", mode, java.util.Arrays.toString(tiers), it.job.operations(), it.level.getGameTime() - began);
            it.check(BlockPos.betweenClosedStream(from, to).allMatch(pos -> it.level.getBlockState(pos).isAir()), "Blocks still stand");
            it.check(it.job.placed() == 50 && it.job.skipped() == 0 && it.got(Items.COBBLESTONE) == (mode == DigMode.VOID ? 0 : 50),
                    "Mined " + it.job.placed() + ", got " + it.got(Items.COBBLESTONE));
            it.check(price < 0 || it.paid() == price, "Paid " + it.paid() + " and not " + price);
            it.check(it.job.operations() <= most, it.job.operations() + " operations, and no more than " + most + " are needed");
        });
    }

    /** A port in a chunk that is loaded but sleeps, as at the edge of what is awake. Its wright hung at the hatch for ever. */
    @GameTest(template = "test_empty", timeoutTicks = 900)
    public static void aWrightLeavesAPortInAChunkThatSleeps(GameTestHelper helper) {
        var camp = new WrightsGameTestsSurvey.Camp(helper, 1200, 0);
        BlockPos home = camp.at.pos().east(16);
        BlockPos stone = camp.middle.getBlockAt(8, 104, 8);
        camp.level.setBlockAndUpdate(home, ModBlocks.WRIGHTPORT.get().defaultBlockState());
        camp.level.setBlockAndUpdate(home.north(2), Blocks.CHEST.defaultBlockState());
        camp.level.setBlockAndUpdate(stone, Blocks.STONE.defaultBlockState());
        var port = (WrightportBlockEntity) camp.level.getBlockEntity(home);
        port.assignOwner(camp.id, "Digger");
        port.setSupplyChest(home.north(2));
        port.refundEnergy(100_000);
        port.setSwarm(Swarm.EMPTY.addWright(tier(WrightTier.SCOUT), null));
        var library = SchematicLibrary.get(camp.level.getServer());
        BuildJob[] job = {null};
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(camp.level.isPositionEntityTicking(stone), "Not awake"))
                .thenExecute(() -> camp.around(1).stream().filter(chunk -> chunk.x > camp.middle.x).forEach(chunk -> camp.hold(chunk, false)))
                .thenWaitUntil(() -> helper.assertTrue(camp.level.isLoaded(home) && !camp.level.isPositionEntityTicking(home), "The port does not sleep"))
                .thenExecute(() -> {
                    var entry = new Schematic.Entry((short) 0, (short) 0, (short) 0, Blocks.STONE.defaultBlockState(), false);
                    helper.assertTrue(JobManager.startMine(camp.player, new Schematic(UUID.randomUUID(), "Mine - Quarry", 1, 1, 1, List.of(entry), stone, stone,
                            camp.level.dimension().location().toString(), 0, 0, 0, true), stone, true, DigMode.VOID, "Mine - Quarry", 0), "It did not start");
                    job[0] = library.jobsFor(camp.id).getFirst();
                })
                .thenWaitUntil(() -> {
                    if (!job[0].finished()) {
                        WrightsGameTestsMeasure.online(camp.player, true);
                        try {
                            JobManager.tickPaste(camp.level.getServer(), library, job[0]);
                        } finally {
                            WrightsGameTestsMeasure.online(camp.player, false);
                        }
                    }
                    helper.assertTrue(job[0].finished() && camp.level.getBlockState(stone).isAir(), "It hangs at the hatch");
                })
                .thenExecute(() -> {
                    library.removeJob(job[0]);
                    camp.hold(false);
                })
                .thenSucceed();
    }

    /** Every tier uses its whole reach: going to the nearest block took 25 stops with a Scout and 10 to 12 with the others. */
    @net.minecraft.gametest.framework.GameTestGenerator
    public static java.util.Collection<net.minecraft.gametest.framework.TestFunction> aFlatQuarryTakesFewStops() {
        List<net.minecraft.gametest.framework.TestFunction> tests = new ArrayList<>();
        for (DigMode mode : new DigMode[] {DigMode.KEEP, DigMode.VOID}) {
            for (int tier = WrightTier.SCOUT; tier <= WrightTier.APEX; tier++) {
                int level = tier;
                int most = tier == WrightTier.SCOUT ? 16 : 11;
                tests.add(new net.minecraft.gametest.framework.TestFunction("defaultBatch", "flat_quarry_" + mode.name().toLowerCase(java.util.Locale.ROOT) + "_" + tier,
                        WrightsMod.MOD_ID + ":test_empty", 1500, 0L, true, helper -> flatQuarry(helper, mode, most, level)));
            }
            tests.add(new net.minecraft.gametest.framework.TestFunction("defaultBatch", "flat_quarry_" + mode.name().toLowerCase(java.util.Locale.ROOT) + "_crew",
                    WrightsMod.MOD_ID + ":test_empty", 1500, 0L, true, helper -> flatQuarry(helper, mode, 24, WrightTier.SCOUT, WrightTier.VECTOR, WrightTier.APEX)));
        }
        return tests;
    }

    private static List<BlockPos> standing(Site site) {
        return BlockPos.betweenClosedStream(site.first, site.first.offset(4, 2, 1)).map(BlockPos::immutable).filter(pos -> !site.level.getBlockState(pos).isAir()).toList();
    }

    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void aScoutDigsAWholeWall(GameTestHelper helper) {
        var site = wall(helper);
        site.run(() -> {
            if (site.job.finished()) {
                site.check(standing(site).isEmpty() && site.job.placed() == 30 && site.job.skipped() == 0 && site.got(Items.COBBLESTONE) == 30,
                        "Mined " + site.job.placed() + ", standing " + standing(site).size() + ", got " + site.got(Items.COBBLESTONE));
                helper.succeed();
            }
        });
    }

    /** What the job did not take itself is told, or a block seems to be lost. */
    @GameTest(template = "test_empty", timeoutTicks = 1200)
    public static void blocksThatWereGoneAreTold(GameTestHelper helper) {
        var site = wall(helper);
        site.run(() -> {
            var left = standing(site);
            if (!site.job.finished() && left.size() == 1) {
                site.level.setBlockAndUpdate(left.getFirst(), Blocks.AIR.defaultBlockState());
            } else if (site.job.finished()) {
                site.check(site.job.placed() == 29 && site.got(Items.COBBLESTONE) == 29, "Mined " + site.job.placed() + ", got " + site.got(Items.COBBLESTONE));
                String told = JobManager.minedDetail(site.job).toString();
                site.check(told.contains("done_gone"), "It says " + told);
                helper.succeed();
            }
        });
    }

    /** Writing the file while the server runs makes the loader read it again half a second later, and that undoes what was set since. */
    @GameTest(template = "test_empty", timeoutTicks = 1_000_000)
    public static void movingPricesDoesNotUndoLaterSettings(GameTestHelper helper) {
        // No other test looks at this one.
        boolean before = WrightsConfig.ALLOW_INFO.get();
        WrightsConfig.ENERGY_PRICES.set(0);
        WrightsConfig.movePrices();
        WrightsConfig.ALLOW_INFO.set(!before);
        // Ticks go as fast as they can in a test, and the loader waits in real time.
        long end = System.nanoTime() + 2_500_000_000L;
        lookAgain(helper, before, end);
    }

    private static void lookAgain(GameTestHelper helper, boolean before, long end) {
        boolean undone = WrightsConfig.ALLOW_INFO.get() == before;
        if (!undone && System.nanoTime() < end) {
            helper.runAfterDelay(1, () -> lookAgain(helper, before, end));
            return;
        }
        WrightsConfig.ALLOW_INFO.set(before);
        helper.assertTrue(!undone, "The settings were read again and undid what was set");
        helper.succeed();
    }

    /** The old defaults move once. A price somebody chose stays. */
    @GameTest(template = "test_empty")
    public static void oldPricesMoveOnce(GameTestHelper helper) {
        int mine = WrightsConfig.ENERGY_MINE.get();
        int voided = WrightsConfig.ENERGY_VOID.get();
        try {
            WrightsConfig.ENERGY_PRICES.set(0);
            WrightsConfig.ENERGY_MINE.set(125);
            WrightsConfig.ENERGY_VOID.set(300);
            WrightsConfig.movedPrices();
            helper.assertTrue(WrightsConfig.ENERGY_MINE.get() == 200 && WrightsConfig.ENERGY_VOID.get() == 300, "Wrong prices moved");
            WrightsConfig.ENERGY_MINE.set(125);
            WrightsConfig.movedPrices();
            helper.assertTrue(WrightsConfig.ENERGY_MINE.get() == 125, "Moved twice");
        } finally {
            WrightsConfig.ENERGY_MINE.set(mine);
            WrightsConfig.ENERGY_VOID.set(voided);
            WrightsConfig.ENERGY_PRICES.set(1);
        }
        helper.succeed();
    }

    /** Signs on the stone itself and on the sand over it: an item for each in the chest, none when the blocks are thrown away. */
    private static void signs(GameTestHelper helper, DigMode mode, ItemStack wright) {
        var site = new Site(helper, 100_000, List.of(wright), Blocks.STONE);
        site.level.setBlockAndUpdate(site.first.above(), Blocks.SAND.defaultBlockState());
        site.level.setBlockAndUpdate(site.first.above(2), Blocks.OAK_SIGN.defaultBlockState());
        site.level.setBlockAndUpdate(site.first.west(), Blocks.BIRCH_WALL_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.WallSignBlock.FACING, net.minecraft.core.Direction.WEST));
        site.level.setBlockAndUpdate(site.first.below(), Blocks.CHERRY_HANGING_SIGN.defaultBlockState());
        for (BlockPos at : List.of(site.first.above(2), site.first.west(), site.first.below())) {
            var sign = (net.minecraft.world.level.block.entity.SignBlockEntity) site.level.getBlockEntity(at);
            sign.setText(sign.getFrontText().setMessage(0, net.minecraft.network.chat.Component.literal("Home")), true);
        }
        helper.assertTrue(site.start(mode), "The job did not start");
        int[] after = {0};
        site.run(() -> {
            // Sand takes some ticks to fall.
            if (!site.job.finished() || ++after[0] < 40) {
                return;
            }
            int each = mode == DigMode.VOID ? 0 : 1;
            for (Item item : List.of(Items.OAK_SIGN, Items.BIRCH_SIGN, Items.CHERRY_HANGING_SIGN)) {
                site.check(site.got(item) == each, mode + " gave " + site.got(item) + " " + item);
            }
            site.check(site.job.left() == 0 && site.job.placed() == 1, "Left " + site.job.left());
            var lying = site.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(site.first).inflate(5));
            site.check(lying.stream().noneMatch(item -> item.getItem().getItem() instanceof net.minecraft.world.item.SignItem), "A sign lies on the ground");
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSignGoesInTheChest(GameTestHelper helper) {
        signs(helper, DigMode.KEEP, tier(WrightTier.VECTOR));
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSignGoesInTheChestWithFortune(GameTestHelper helper) {
        signs(helper, DigMode.FORTUNE, with(WrightTier.VECTOR, ModItems.FORTUNE_MODULE_2));
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSignGoesInTheChestWithSilkTouch(GameTestHelper helper) {
        signs(helper, DigMode.SILK, with(WrightTier.VECTOR, ModItems.SILK_TOUCH_MODULE));
    }

    @GameTest(template = "test_empty", timeoutTicks = 400)
    public static void aSignIsGoneWithVoid(GameTestHelper helper) {
        signs(helper, DigMode.VOID, tier(WrightTier.VECTOR));
    }
}
