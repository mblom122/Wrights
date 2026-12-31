package com.wrights.job;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.wrights.WrightsMod;
import com.wrights.block.ModBlocks;
import com.wrights.block.WrightportBlockEntity;
import com.wrights.blueprint.BlueprintSessions;
import com.wrights.blueprint.MineLaunch;
import com.wrights.blueprint.MirrorLaunch;
import com.wrights.blueprint.OreScan;
import com.wrights.blueprint.Shapes;
import com.wrights.blueprint.ShapeLaunch;
import com.wrights.item.ControllerModules;
import com.wrights.item.ModItems;
import com.wrights.network.BlueprintPayloads;
import com.wrights.platform.Nbt;
import com.wrights.platform.Players;
import com.wrights.schematic.Schematic;
import com.wrights.schematic.SchematicLibrary;
import com.wrights.util.BlockFilters;
import com.wrights.util.KeptBlocks;
import com.wrights.platform.Entities;

/** No job removes a block that holds something, or one that can never be moved. */
@GameTestHolder(WrightsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WrightsGameTestsKept {
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();

    private WrightsGameTestsKept() {
    }

    /** High over the test's floor, with a player whose jobs are done at once. */
    private static final class Site {
        private final GameTestHelper helper;
        /** Eight tests stand in a row, so the one below or above another in the next row is not at its height either. */
        private static final int HEIGHTS = 9;
        private static int sites;
        private final ServerLevel level;
        private final ServerPlayer player;
        private final BlockPos at;

        Site(GameTestHelper helper) {
            // The rows are longer than the room between two tests, so a test and those around it each have a height of their own.
            this(helper, new BlockPos(0, 40 + 30 * (sites++ % HEIGHTS), 0));
        }

        /** For what is as high as the world: between two rows of tests. */
        Site(GameTestHelper helper, BlockPos at) {
            this.helper = helper;
            level = helper.getLevel();
            this.at = helper.absolutePos(at);
            player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "Keeper"));
            player.setGameMode(GameType.CREATIVE);
            Entities.put(player, this.at.getX() + 0.5, this.at.getY(), this.at.getZ() + 1.5);
            Players.items(player.getInventory()).set(Players.slot(player.getInventory()), new ItemStack(ModItems.CONTROLLER.get()));
            BlueprintSessions.get(player).setInstantJobs(true);
        }

        /** A torch that breaks would fall on the tests far below, so its item is taken away at once. */
        void sweepTorches() {
            level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(14, 30, 14), item -> item.getItem().is(Items.TORCH)).forEach(ItemEntity::discard);
        }

        void set(int x, Block block) {
            level.setBlockAndUpdate(at.east(x), block.defaultBlockState());
        }

        boolean is(int x, Block block) {
            return level.getBlockState(at.east(x)).is(block);
        }

        Container container(int x) {
            return (Container) level.getBlockEntity(at.east(x));
        }

        void chest(int x) {
            set(x, Blocks.CHEST);
            container(x).setItem(3, new ItemStack(Items.DIAMOND, 5));
        }

        void sign(int x) {
            set(x, Blocks.OAK_SIGN);
            SignBlockEntity sign = (SignBlockEntity) level.getBlockEntity(at.east(x));
            sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
        }

        void port(int x, int energy) {
            set(x, ModBlocks.WRIGHTPORT.get());
            ((WrightportBlockEntity) level.getBlockEntity(at.east(x))).energyStorage().loadAmount(energy);
        }

        void loot(int x) {
            set(x, Blocks.BARREL);
            ((RandomizableContainerBlockEntity) level.getBlockEntity(at.east(x))).setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, 7L);
        }

        /** Stone, then five blocks that stay, then a sign that goes, then stone: a full and an empty container, a spawner and special blocks. */
        void row() {
            set(0, Blocks.STONE);
            chest(1);
            set(2, Blocks.SPAWNER);
            set(3, Blocks.BUDDING_AMETHYST);
            set(4, Blocks.FURNACE);
            set(5, Blocks.REINFORCED_DEEPSLATE);
            sign(6);
            set(7, Blocks.STONE);
        }

        void rowStands() {
            check(container(1) != null && container(1).countItem(Items.DIAMOND) == 5, "The chest or its diamonds are gone");
            check(is(2, Blocks.SPAWNER), "The spawner is gone");
            check(is(3, Blocks.BUDDING_AMETHYST), "The budding amethyst is gone");
            check(is(4, Blocks.FURNACE), "The furnace is gone");
            check(is(5, Blocks.REINFORCED_DEEPSLATE), "The reinforced deepslate is gone");
            var fell = level.getEntitiesOfClass(ItemEntity.class, new AABB(at).expandTowards(7, 0, 0).inflate(4, 12, 4));
            check(fell.isEmpty(), "Something fell out at " + at.toShortString() + ": " + fell.stream().map(item -> item.getItem() + " at " + item.blockPosition().toShortString() + " age " + item.getAge()).toList());
        }

        BuildJob work() {
            SchematicLibrary library = SchematicLibrary.get(level.getServer());
            BuildJob job = library.jobsFor(player.getUUID()).stream().filter(each -> !each.finished()).findFirst().orElse(null);
            check(job != null, "No job started");
            CellPlacement.placeAll(level, player, library, job, library.schematic(job.schematicId()).orElseThrow());
            return job;
        }

        /** A build of its own over that block, with both options on. */
        BuildJob build(int x, BlockState state, CompoundTag nbt, boolean blocks, boolean data) {
            BlockPos pos = at.east(x);
            BuildJob job = BuildJob.paste(player.getUUID(), player.getUUID(), level.dimension(), pos, UUID.randomUUID(), 1);
            job.setPasteOptions(false, blocks, blocks, data);
            place(job, x, state, nbt);
            return job;
        }

        void place(BuildJob job, int x, BlockState state, CompoundTag nbt) {
            CellPlacement.placeOne(level, player, job, at.east(x), new Schematic.Entry((short) 0, (short) 0, (short) 0, state, false, nbt, nbt != null), true);
        }

        void undo(BuildJob job, int x) {
            check(job.beginUndo(), "Nothing to undo");
            JobManager.removeOne(level, player, SchematicLibrary.get(level.getServer()), job, null, at.east(x), job.pollRefund(), true);
        }

        void check(boolean ok, String otherwise) {
            helper.assertTrue(ok, otherwise);
        }
    }

    private static void quarry(GameTestHelper helper, int style, boolean voiding) {
        Site site = new Site(helper);
        site.row();
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(7), style, voiding ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP, 0, false));
        BuildJob job = site.work();
        site.rowStands();
        site.check(site.is(0, Blocks.AIR) && site.is(7, Blocks.AIR), "The stone was not dug");
        site.check(site.is(6, Blocks.AIR), "The sign was not dug");
        site.check(job.left() == 5, "Left " + job.left());
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aQuarryLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.QUARRY, false);
    }

    @GameTest(template = "test_empty")
    public static void aQuarryThatVoidsLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.QUARRY, true);
    }

    @GameTest(template = "test_empty")
    public static void aTunnelLeavesThem(GameTestHelper helper) {
        quarry(helper, BlueprintPayloads.MineArea.DIG, true);
    }

    /** A sign is no reason to leave a block, with words or without. */
    @GameTest(template = "test_empty")
    public static void whatASignHangsOnIsDug(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int x = 0; x < 5; x++) {
            set(site, x, 0, Blocks.STONE.defaultBlockState());
        }
        set(site, 0, 1, Blocks.OAK_SIGN.defaultBlockState());
        SignBlockEntity sign = (SignBlockEntity) site.level.getBlockEntity(site.at.above());
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
        set(site, 1, 1, Blocks.TORCH.defaultBlockState());
        set(site, 2, 1, Blocks.OAK_SIGN.defaultBlockState());
        // A chest stands without the block under it.
        set(site, 3, 1, Blocks.CHEST.defaultBlockState());
        ((Container) site.level.getBlockEntity(site.at.offset(3, 1, 0))).setItem(0, new ItemStack(Items.DIAMOND));
        set(site, 5, 0, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.WallSignBlock.FACING, net.minecraft.core.Direction.EAST));
        sign = (SignBlockEntity) site.level.getBlockEntity(site.at.east(5));
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Mine")), true);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(4), BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(site.is(0, Blocks.AIR) && site.level.getBlockState(site.at.above()).isAir(), "The sign kept its block");
        site.check(site.is(4, Blocks.AIR) && site.is(5, Blocks.AIR), "The sign on the wall kept its block");
        site.check(site.is(1, Blocks.AIR) && site.is(2, Blocks.AIR) && site.is(3, Blocks.AIR), "A torch, an empty sign or a chest kept its block");
        site.check(site.level.getBlockState(site.at.offset(3, 1, 0)).is(Blocks.CHEST), "The chest is gone");
        site.check(job.left() == 0, "Left " + job.left());
        site.sweepTorches();
        helper.succeed();
    }

    private static void words(Site site, int x, int y) {
        set(site, x, y, Blocks.OAK_SIGN.defaultBlockState());
        write(site, site.at.offset(x, y, 0));
    }

    private static void write(Site site, BlockPos pos) {
        SignBlockEntity sign = (SignBlockEntity) site.level.getBlockEntity(pos);
        sign.setText(sign.getFrontText().setMessage(0, Component.literal("Home")), true);
    }

    private static boolean says(Site site, BlockPos pos) {
        return site.level.getBlockEntity(pos) instanceof SignBlockEntity sign && sign.getFrontText().getMessage(0, false).getString().equals("Home");
    }

    /** Twelve stones in a row with something that falls on most of them. */
    private static void columns(Site site) {
        for (int x = 0; x < 12; x++) {
            set(site, x, 0, STONE);
        }
        set(site, 0, 1, Blocks.SAND.defaultBlockState());
        words(site, 0, 2);
        set(site, 1, 1, Blocks.SAND.defaultBlockState());
        set(site, 1, 2, Blocks.TORCH.defaultBlockState());
        set(site, 2, 1, Blocks.SUSPICIOUS_SAND.defaultBlockState());
        set(site, 3, 1, Blocks.SUSPICIOUS_GRAVEL.defaultBlockState());
        for (int y = 1; y <= 3; y++) {
            set(site, 4, y, Blocks.RED_CONCRETE_POWDER.defaultBlockState());
        }
        set(site, 4, 4, Blocks.RED_BANNER.defaultBlockState());
        ItemStack banner = new ItemStack(Items.RED_BANNER);
        banner.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Ours"));
        ((net.minecraft.world.level.block.entity.BannerBlockEntity) site.level.getBlockEntity(site.at.offset(4, 4, 0))).applyComponentsFromItemStack(banner);
        set(site, 5, 1, Blocks.ANVIL.defaultBlockState());
        words(site, 5, 2);
        // A chest hangs in the air when the gravel under it falls.
        set(site, 6, 1, Blocks.GRAVEL.defaultBlockState());
        set(site, 6, 2, Blocks.CHEST.defaultBlockState());
        ((Container) site.level.getBlockEntity(site.at.offset(6, 2, 0))).setItem(0, new ItemStack(Items.DIAMOND, 5));
        for (int y = 1; y <= 4; y++) {
            set(site, 7, y, Blocks.SAND.defaultBlockState());
        }
        words(site, 7, 5);
        // The stone over the sand does not fall, and neither does the sign on it.
        set(site, 8, 1, Blocks.SAND.defaultBlockState());
        set(site, 8, 2, STONE);
        words(site, 8, 3);
        set(site, 9, 1, Blocks.SAND.defaultBlockState());
        set(site, 10, 1, Blocks.SAND.defaultBlockState());
        set(site, 10, 2, Blocks.SAND.defaultBlockState());
        site.level.setBlockAndUpdate(site.at.offset(10, 2, 1), Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(net.minecraft.world.level.block.WallSignBlock.FACING, Direction.SOUTH));
        write(site, site.at.offset(10, 2, 1));
        set(site, 11, 1, Blocks.SAND.defaultBlockState());
        set(site, 11, 2, Blocks.SUSPICIOUS_SAND.defaultBlockState());
    }

    private static void columnsStand(Site site) {
        for (int x : new int[] {2, 3, 4, 11}) {
            site.check(site.is(x, Blocks.STONE), "The stone was taken from column " + x);
        }
        for (int x : new int[] {0, 1, 5, 6, 7, 8, 9, 10}) {
            site.check(!site.is(x, Blocks.STONE), "The stone was left in column " + x);
        }
        for (BlockPos sign : List.of(site.at.offset(0, 2, 0), site.at.offset(5, 2, 0), site.at.offset(7, 5, 0), site.at.offset(10, 2, 1))) {
            site.check(!says(site, sign), "The sign still hangs in column " + (sign.getX() - site.at.getX()));
        }
        site.check(says(site, site.at.offset(8, 3, 0)), "The sign on the stone that did not fall is gone");
        site.check(site.level.getEntitiesOfClass(ItemEntity.class, new AABB(site.at).inflate(14)).stream().noneMatch(item -> item.getItem().is(Items.OAK_SIGN)), "A sign lies on the ground");
        site.check(site.level.getBlockState(site.at.offset(4, 4, 0)).is(Blocks.RED_BANNER), "The banner is gone");
        site.check(site.level.getBlockState(site.at.offset(2, 1, 0)).is(Blocks.SUSPICIOUS_SAND) && site.level.getBlockState(site.at.offset(11, 2, 0)).is(Blocks.SUSPICIOUS_SAND)
                && site.level.getBlockState(site.at.offset(3, 1, 0)).is(Blocks.SUSPICIOUS_GRAVEL), "Suspicious sand or gravel is gone");
        site.check(site.level.getBlockEntity(site.at.offset(6, 2, 0)) instanceof Container chest && chest.countItem(Items.DIAMOND) == 5, "The chest is gone");
    }

    private static void digUnderColumns(GameTestHelper helper, int style, com.wrights.dig.DigMode mode) {
        Site site = new Site(helper);
        columns(site);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(11), style, mode, 0, false));
        BuildJob job = site.work();
        site.check(job.left() == 4, "Left " + job.left());
        // Sand falls some ticks later.
        helper.onEachTick(site::sweepTorches);
        helper.runAfterDelay(40, () -> {
            columnsStand(site);
            site.sweepTorches();
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void aQuarryLeavesWhatWouldFallWithData(GameTestHelper helper) {
        digUnderColumns(helper, BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.KEEP);
    }

    @GameTest(template = "test_empty")
    public static void aQuarryThatVoidsLeavesWhatWouldFallWithData(GameTestHelper helper) {
        digUnderColumns(helper, BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.VOID);
    }

    @GameTest(template = "test_empty")
    public static void aTunnelLeavesWhatWouldFallWithData(GameTestHelper helper) {
        digUnderColumns(helper, BlueprintPayloads.MineArea.DIG, com.wrights.dig.DigMode.VOID);
    }

    /** A sign under a sign, and a sign on sand that rests on a torch: what breaks first takes the next one with it. */
    @GameTest(template = "test_empty")
    public static void aChainThatEndsInASignIsDug(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int x = 0; x < 4; x++) {
            site.set(x, Blocks.STONE);
        }
        for (int x : new int[] {0, 1}) {
            set(site, x, -1, Blocks.OAK_HANGING_SIGN.defaultBlockState());
            set(site, x, -2, Blocks.OAK_HANGING_SIGN.defaultBlockState());
        }
        write(site, site.at.offset(0, -2, 0));
        for (int x : new int[] {2, 3}) {
            set(site, x, 1, Blocks.TORCH.defaultBlockState());
            set(site, x, 2, Blocks.SAND.defaultBlockState());
        }
        words(site, 2, 3);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(3), BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        helper.onEachTick(site::sweepTorches);
        helper.runAfterDelay(40, () -> {
            site.check(site.is(0, Blocks.AIR) && !says(site, site.at.offset(0, -2, 0)), "The sign under the sign stays");
            site.check(site.is(2, Blocks.AIR) && !says(site, site.at.offset(2, 3, 0)), "The sign over the torch stays");
            site.check(site.is(1, Blocks.AIR) && site.is(3, Blocks.AIR) && job.left() == 0, "Left " + job.left());
            site.sweepTorches();
            helper.succeed();
        });
    }

    /** What stands on the block breaks, and the sign on top of that goes with it. */
    @GameTest(template = "test_empty")
    public static void aSignOnACactusOrADoorGoesToo(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int x : new int[] {0, 2, 4, 6}) {
            set(site, x, -1, Blocks.STONE.defaultBlockState());
            site.set(x, x == 0 ? Blocks.SAND : Blocks.STONE);
        }
        set(site, 0, 1, Blocks.CACTUS.defaultBlockState());
        words(site, 0, 2);
        set(site, 2, 1, Blocks.SAND.defaultBlockState());
        set(site, 2, 2, Blocks.CACTUS.defaultBlockState());
        words(site, 2, 3);
        for (int x : new int[] {4, 6}) {
            door(site, x, 1);
        }
        words(site, 4, 3);
        MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(6), BlueprintPayloads.MineArea.QUARRY, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        helper.runAfterDelay(40, () -> {
            site.check(site.is(0, Blocks.AIR) && !says(site, site.at.offset(0, 2, 0)), "The sign on the cactus stays");
            // The sand over it falls down in its place.
            site.check(site.is(2, Blocks.SAND) && !says(site, site.at.offset(2, 3, 0)), "The sign on the cactus over the sand stays: " + site.level.getBlockState(site.at.east(2)));
            site.check(site.is(4, Blocks.AIR) && !says(site, site.at.offset(4, 3, 0)), "The sign on the door stays");
            site.check(site.is(6, Blocks.AIR) && job.left() == 0, "Left " + job.left());
            helper.succeed();
        });
    }

    private static void door(Site site, int x, int y) {
        var door = Blocks.OAK_DOOR.defaultBlockState();
        site.level.setBlock(site.at.offset(x, y, 0), door, 2);
        site.level.setBlock(site.at.offset(x, y + 1, 0), door.setValue(net.minecraft.world.level.block.DoorBlock.HALF, net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 2);
    }

    /** One half of a door takes the other with it. */
    @GameTest(template = "test_empty")
    public static void theOtherHalfOfADoorCounts(GameTestHelper helper) {
        Site site = new Site(helper);
        site.set(0, Blocks.STONE);
        door(site, 0, 1);
        BlockPos hung = site.at.offset(1, 1, 0);
        set(site, 1, 1, Blocks.RED_WALL_BANNER.defaultBlockState().setValue(net.minecraft.world.level.block.WallBannerBlock.FACING, net.minecraft.core.Direction.EAST));
        BlockPos upper = site.at.offset(0, 2, 0);
        site.check(!KeptBlocks.fromDigging(site.level, upper), "A plain banner holds it");
        ItemStack banner = new ItemStack(Items.RED_BANNER);
        banner.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Ours"));
        ((net.minecraft.world.level.block.entity.BannerBlockEntity) site.level.getBlockEntity(hung)).applyComponentsFromItemStack(banner);
        site.check(KeptBlocks.fromDigging(site.level, upper), "The banner on the lower half would be lost");
        site.level.removeBlock(upper, false);
        site.check(!site.level.getBlockState(hung).is(Blocks.RED_WALL_BANNER), "The banner stays anyway");
        helper.succeed();
    }

    /** Nobody can tell what is at the far end, so the block stays. */
    @GameTest(template = "test_empty")
    public static void whatIsTooLongToFollowStays(GameTestHelper helper) {
        Site site = new Site(helper, new BlockPos(0, 40, 9));
        site.set(0, Blocks.STONE);
        var scaffold = Blocks.SCAFFOLDING.defaultBlockState().setValue(net.minecraft.world.level.block.ScaffoldingBlock.DISTANCE, 0);
        for (int y = 1; y <= 200; y++) {
            site.level.setBlock(site.at.above(y), scaffold, 2);
        }
        site.check(!KeptBlocks.fromDigging(site.level, site.at), "200 scaffolds hold it");
        for (int y = 201; y <= 300; y++) {
            site.level.setBlock(site.at.above(y), scaffold, 2);
        }
        boolean kept = KeptBlocks.fromDigging(site.level, site.at);
        for (int y = 300; y > 0; y--) {
            site.level.setBlock(site.at.above(y), Blocks.AIR.defaultBlockState(), 2);
        }
        site.check(kept, "300 scaffolds were followed to the end");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void stairsTakeSandWithASign(GameTestHelper helper) {
        Site site = new Site(helper);
        Entities.put(site.player, site.at.getX() - 0.5, site.at.getY(), site.at.getZ() + 0.5);
        for (int x = 0; x < 4; x++) {
            for (int y = -4; y < 1 - x; y++) {
                set(site, x, y, STONE);
            }
            set(site, x, 1 - x, Blocks.SAND.defaultBlockState());
            words(site, x, 2 - x);
        }
        MineLaunch.stairs(site.player, new BlueprintPayloads.MineStairs(site.at.west(), 1, 0, 0, 3, 3, false, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        helper.runAfterDelay(40, () -> {
            site.check(job.placed() > 0, "Nothing was dug");
            // Three steps down, so the last column is not touched.
            for (int x = 0; x < 4; x++) {
                site.check(says(site, site.at.offset(x, 2 - x, 0)) == (x == 3), "The sign over step " + x);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void mirrorMiningTakesSandWithASign(GameTestHelper helper) {
        Site site = new Site(helper);
        Entities.put(site.player, site.at.getX() + 2.5, site.at.getY(), site.at.getZ() + 1.5);
        site.set(0, Blocks.STONE);
        site.set(4, Blocks.STONE);
        site.set(1, Blocks.STONE);
        site.set(3, Blocks.STONE);
        set(site, 4, 1, Blocks.SAND.defaultBlockState());
        words(site, 4, 2);
        for (int x : new int[] {0, 1}) {
            MirrorLaunch.mine(site.player, new BlueprintPayloads.MirrorMine(site.at.east(x), Block.getId(STONE), site.at.east(2),
                    Direction.EAST.get3DDataValue(), 0, 1, false, true, false));
            for (BuildJob job : new ArrayList<>(SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()))) {
                if (!job.finished()) {
                    site.work();
                }
            }
        }
        helper.runAfterDelay(40, () -> {
            site.check(site.is(4, Blocks.AIR) || site.is(4, Blocks.SAND), "The stone under the sand and the sign stayed");
            site.check(!says(site, site.at.offset(4, 2, 0)), "The sign still stands in the air");
            site.check(site.is(3, Blocks.AIR), "Nothing was mirrored");
            helper.succeed();
        });
    }

    /** What is built in its place holds the sand up, or the sign on it goes. A sign never keeps the block. */
    @GameTest(template = "test_empty")
    public static void clearingForABuildTakesWhatHoldsUpASign(GameTestHelper helper) {
        Site site = new Site(helper);
        for (int x = 0; x < 4; x++) {
            site.set(x, Blocks.STONE);
        }
        set(site, 0, 1, Blocks.SAND.defaultBlockState());
        words(site, 0, 2);
        set(site, 1, -1, Blocks.GRASS_BLOCK.defaultBlockState());
        set(site, 1, 1, Blocks.SAND.defaultBlockState());
        words(site, 1, 2);
        words(site, 2, 1);
        BuildJob planks = site.build(0, Blocks.OAK_PLANKS.defaultBlockState(), null, true, true);
        BuildJob grass = site.build(1, Blocks.SHORT_GRASS.defaultBlockState(), null, true, true);
        BuildJob sign = site.build(2, Blocks.OAK_PLANKS.defaultBlockState(), null, true, true);
        BuildJob plain = site.build(3, Blocks.OAK_PLANKS.defaultBlockState(), null, true, true);
        helper.runAfterDelay(40, () -> {
            site.check(site.is(0, Blocks.OAK_PLANKS) && planks.left() == 0 && says(site, site.at.offset(0, 2, 0)), "Planks under the sand");
            site.check(!site.is(1, Blocks.STONE) && grass.left() == 0 && !says(site, site.at.offset(1, 2, 0)), "Grass under the sand");
            site.check(site.is(2, Blocks.OAK_PLANKS) && sign.left() == 0, "Planks under the sign");
            site.check(site.is(3, Blocks.OAK_PLANKS) && plain.left() == 0, "Planks under nothing");
            helper.succeed();
        });
    }

    /** A sign that the player put up on a build does not stop undoing it. What the build itself put up goes, in any order. */
    @GameTest(template = "test_empty")
    public static void undoTakesWhatHoldsUpASign(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob sand = site.build(0, STONE, null, true, true);
        set(site, 0, 1, Blocks.SAND.defaultBlockState());
        words(site, 0, 2);
        BuildJob sign = site.build(1, STONE, null, true, true);
        words(site, 1, 1);
        BuildJob plain = site.build(2, STONE, null, true, true);
        set(site, 2, 1, Blocks.SAND.defaultBlockState());
        site.undo(sand, 0);
        site.undo(sign, 1);
        site.undo(plain, 2);
        site.check(!site.is(0, Blocks.STONE) && sand.left() == 0, "The stone under the sand stayed");
        site.check(!site.is(1, Blocks.STONE) && sign.left() == 0, "The stone under the sign stayed");
        site.check(site.is(2, Blocks.AIR) && plain.left() == 0, "Sand alone kept its stone");
        words(site, 3, 1);
        CompoundTag nbt = site.level.getBlockEntity(site.at.offset(3, 1, 0)).saveWithoutMetadata(site.level.registryAccess());
        set(site, 3, 1, Blocks.AIR.defaultBlockState());
        for (boolean used : new boolean[] {false, true}) {
            site.set(3, Blocks.AIR);
            BuildJob both = BuildJob.paste(site.player.getUUID(), site.player.getUUID(), site.level.dimension(), site.at.east(3), UUID.randomUUID(), 2);
            both.setPasteOptions(false, true, true, true);
            site.place(both, 3, STONE, null);
            CellPlacement.placeOne(site.level, site.player, both, site.at.offset(3, 1, 0),
                    new Schematic.Entry((short) 0, (short) 1, (short) 0, Blocks.OAK_SIGN.defaultBlockState(), false, nbt, true), true);
            site.check(says(site, site.at.offset(3, 1, 0)), "The copy has no words");
            if (used) {
                SignBlockEntity mine = (SignBlockEntity) site.level.getBlockEntity(site.at.offset(3, 1, 0));
                mine.setText(mine.getFrontText().setMessage(1, Component.literal("Mine")), true);
            }
            site.check(both.beginUndo(), "Nothing to undo");
            JobManager.removeOne(site.level, site.player, SchematicLibrary.get(site.level.getServer()), both, null, site.at.east(3), both.takeRefund(0), true);
            site.check(site.is(3, Blocks.AIR), "The stone under a sign stayed, written on since: " + used);
        }
        helper.succeed();
    }

    private static void set(Site site, int x, int y, BlockState state) {
        site.level.setBlockAndUpdate(site.at.offset(x, y, 0), state);
    }

    @GameTest(template = "test_empty")
    public static void stairsLeaveThem(GameTestHelper helper) {
        Site site = new Site(helper);
        Entities.put(site.player, site.at.getX() - 0.5, site.at.getY(), site.at.getZ() + 0.5);
        for (int x = 0; x < 4; x++) {
            for (int y = -4; y < 4; y++) {
                level(site, x, y, Blocks.STONE);
            }
        }
        level(site, 0, 1, Blocks.BUDDING_AMETHYST);
        level(site, 1, 0, Blocks.CHEST);
        MineLaunch.stairs(site.player, new BlueprintPayloads.MineStairs(site.at.west(), 1, 0, 1, 3, 3, false, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(site.level.getBlockState(site.at.above()).is(Blocks.BUDDING_AMETHYST), "The budding amethyst is gone");
        site.check(site.is(1, Blocks.CHEST), "The chest is gone");
        site.check(job.placed() > 0 && job.left() == 2, "Dug " + job.placed() + ", left " + job.left());
        helper.succeed();
    }

    private static void level(Site site, int x, int y, Block block) {
        site.level.setBlockAndUpdate(site.at.offset(x, y, 0), block.defaultBlockState());
    }

    @GameTest(template = "test_empty")
    public static void theWayToAnOreLeavesThem(GameTestHelper helper) {
        Site site = new Site(helper);
        Entities.put(site.player, site.at.getX() - 0.5, site.at.getY(), site.at.getZ() + 0.5);
        for (int x = 0; x < 6; x++) {
            for (int y = 0; y < 3; y++) {
                level(site, x, y, x == 2 ? Blocks.BUDDING_AMETHYST : x == 3 ? Blocks.CHEST : Blocks.STONE);
            }
        }
        site.set(6, Blocks.DIAMOND_ORE);
        OreScan.scan(site.player);
        MineLaunch.ores(site.player, new BlueprintPayloads.MineOres(new long[] {site.at.east(6).asLong()}, true, com.wrights.dig.DigMode.VOID, 0, false));
        BuildJob job = site.work();
        site.check(!site.is(6, Blocks.DIAMOND_ORE), "The ore was not dug");
        site.check(!site.is(1, Blocks.STONE), "No tunnel was dug");
        for (int y = 0; y < 3; y++) {
            site.check(site.level.getBlockState(site.at.offset(2, y, 0)).is(Blocks.BUDDING_AMETHYST), "Budding amethyst is gone");
            site.check(site.level.getBlockState(site.at.offset(3, y, 0)).is(Blocks.CHEST), "A chest is gone");
        }
        site.check(job.left() >= 4, "Left " + job.left());
        helper.succeed();
    }

    /** A Scanning Module from an older world comes out of its controller, and gives back all it was made of, whatever is in the way. */
    @GameTest(template = "test_empty")
    public static void anOldScanningModuleGivesItsMaterialsBack(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.setGameMode(GameType.SURVIVAL);
        var module = ModItems.SCANNING_MODULE.get();
        var controller = new ItemStack(ModItems.CONTROLLER.get());
        ControllerModules.fit(controller, new ItemStack(module));
        var inventory = site.player.getInventory();
        for (boolean full : new boolean[] {false, true}) {
            for (int modules = 1; modules <= 2; modules++) {
                for (int i = 0; i < Players.items(inventory).size(); i++) {
                    Players.items(inventory).set(i, full ? new ItemStack(Items.DIRT, 64) : ItemStack.EMPTY);
                }
                var stack = modules == 1 ? ControllerModules.takeLast(controller.copy()) : new ItemStack(module, modules);
                site.check(stack.is(module), "The module did not come out");
                Players.items(inventory).set(Players.slot(inventory), stack);
                var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
                site.player.gameMode.useItem(site.player, site.level, site.player.getItemInHand(hand), hand);
                var dropped = site.level.getEntitiesOfClass(ItemEntity.class, new AABB(site.player.blockPosition()).inflate(4));
                site.check(inventory.countItem(module) == modules - 1, "Modules left: " + inventory.countItem(module));
                for (ItemStack each : com.wrights.item.ControllerModuleItem.materials()) {
                    int count = inventory.countItem(each.getItem())
                            + dropped.stream().filter(item -> item.getItem().is(each.getItem())).mapToInt(item -> item.getItem().getCount()).sum();
                    site.check(count == each.getCount(), each + ": got " + count + ", full " + full);
                }
                dropped.forEach(ItemEntity::discard);
            }
        }
        helper.succeed();
    }

    /** With research on, Scanning is all that a scan asks for. */
    @GameTest(template = "test_empty")
    public static void scanningAsksOnlyForItsResearch(GameTestHelper helper) {
        Site site = new Site(helper);
        site.player.setGameMode(GameType.SURVIVAL);
        site.set(3, Blocks.DIAMOND_ORE);
        var ledger = com.wrights.research.ResearchLedger.get(site.level.getServer());
        ledger.finish(site.player.getUUID(), com.wrights.research.ResearchNode.MINING);
        ItemStack port = new ItemStack(ModItems.PERSONAL_WRIGHTPORT.get());
        com.wrights.energy.PortEnergy.writeItem(port, com.wrights.energy.PortEnergy.itemCapacity(port));
        Players.items(site.player.getInventory()).set(9, port);
        int before = com.wrights.energy.PortEnergy.itemStored(port);
        OreScan.scan(site.player);
        site.check(OreScan.live(site.player, site.level).isEmpty() && com.wrights.energy.PortEnergy.itemStored(port) == before, "It scanned without the research");
        ledger.finish(site.player.getUUID(), com.wrights.research.ResearchNode.SCANNING);
        OreScan.scan(site.player);
        site.check(OreScan.live(site.player, site.level).contains(site.at.east(3)), "The ore was not found");
        site.check(before - com.wrights.energy.PortEnergy.itemStored(port) == com.wrights.WrightsConfig.scanEnergy(), "The scan did not cost what it should");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void mirrorMiningLeavesTheOtherChest(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(4);
        Entities.put(site.player, site.at.getX() + 2.5, site.at.getY(), site.at.getZ() + 1.5);
        site.set(3, Blocks.BUDDING_AMETHYST);
        for (Block block : List.of(Blocks.CHEST, Blocks.BUDDING_AMETHYST)) {
            int x = block == Blocks.CHEST ? 0 : 1;
            // The plane is between the two, so 0 and 4 are each other's copy, and 1 and 3.
            MirrorLaunch.mine(site.player, new BlueprintPayloads.MirrorMine(site.at.east(x), Block.getId(block.defaultBlockState()), site.at.east(2),
                    Direction.EAST.get3DDataValue(), 0, 1, false, true, false));
            for (BuildJob job : new ArrayList<>(SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()))) {
                if (!job.finished()) {
                    site.work();
                }
            }
        }
        site.check(site.is(4, Blocks.CHEST) && site.container(4).countItem(Items.DIAMOND) == 5, "The mirrored chest was emptied");
        site.check(site.is(3, Blocks.BUDDING_AMETHYST), "The mirrored budding amethyst is gone");
        helper.succeed();
    }

    /** Both options on: what holds something stays and is counted, and an empty chest goes. */
    @GameTest(template = "test_empty")
    public static void aBlueprintReplacesOnlyWhatIsEmpty(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(0);
        site.set(1, Blocks.JUKEBOX);
        ((Container) site.level.getBlockEntity(site.at.east(1))).setItem(0, new ItemStack(Items.MUSIC_DISC_CAT));
        site.port(2, 500);
        site.set(3, Blocks.SPAWNER);
        site.set(4, Blocks.BUDDING_AMETHYST);
        site.loot(5);
        site.set(6, Blocks.CAMPFIRE);
        WrightsGameTestsHelp.cook((net.minecraft.world.level.block.entity.CampfireBlockEntity) site.level.getBlockEntity(site.at.east(6)), site.player, new ItemStack(Items.BEEF));
        List<Block> kept = List.of(Blocks.CHEST, Blocks.JUKEBOX, ModBlocks.WRIGHTPORT.get(), Blocks.SPAWNER, Blocks.BUDDING_AMETHYST, Blocks.BARREL, Blocks.CAMPFIRE);
        for (int x = 0; x < kept.size(); x++) {
            BuildJob job = site.build(x, STONE, null, true, true);
            site.check(site.is(x, kept.get(x)), kept.get(x) + " was replaced");
            site.check(job.left() == 1 && job.skipped() == 1, kept.get(x) + ": left " + job.left() + ", skipped " + job.skipped());
        }
        site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The chest was emptied");
        site.check(((RandomizableContainerBlockEntity) site.level.getBlockEntity(site.at.east(5))).getLootTable() != null, "Looking opened the loot");
        for (Block block : List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.OAK_SIGN, Blocks.DIRT)) {
            site.set(7, block);
            BuildJob job = site.build(7, STONE, null, true, true);
            site.check(site.is(7, Blocks.STONE) && job.left() == 0, "An empty " + block + " was not replaced");
        }
        site.sign(7);
        BuildJob over = site.build(7, STONE, null, true, false);
        site.check(site.is(7, Blocks.STONE) && over.left() == 0, "A sign with words was not replaced like any other block");
        site.set(7, Blocks.CHEST);
        site.build(7, STONE, null, true, false);
        site.check(site.is(7, Blocks.CHEST), "The chest needs its own option");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void aShapeLeavesThem(GameTestHelper helper) {
        Site site = new Site(helper);
        site.chest(0);
        site.set(1, Blocks.CHEST);
        site.set(2, Blocks.BUDDING_AMETHYST);
        site.set(3, Blocks.DIRT);
        for (int x = 0; x < 4; x++) {
            BlockPos pos = site.at.east(x);
            BuildJob job = BuildJob.shape(site.player.getUUID(), UUID.randomUUID(), site.level.dimension(), pos, pos);
            job.setPasteOptions(false, true, true, false, false, false, false);
            site.place(job, x, STONE, null);
            site.check(job.left() == (x < 3 ? 1 : 0), "Block " + x + " left " + job.left());
        }
        site.check(site.is(0, Blocks.CHEST) && site.container(0).countItem(Items.DIAMOND) == 5 && site.is(1, Blocks.CHEST), "A chest is gone");
        site.check(site.is(2, Blocks.BUDDING_AMETHYST) && site.is(3, Blocks.STONE), "The wrong block was replaced");
        helper.succeed();
    }

    /** Works on the player's one job until it is done. */
    private static BuildJob finish(Site site) {
        SchematicLibrary library = SchematicLibrary.get(site.level.getServer());
        BuildJob job = library.jobsFor(site.player.getUUID()).stream().reduce((first, last) -> last).orElse(null);
        site.check(job != null, "Nothing started");
        for (int i = 0; i < 60 && !job.finished(); i++) {
            WrightsGameTestsMeasure.online(site.player, true);
            try {
                ShapeJobs.tickShape(site.level.getServer(), library, job);
            } finally {
                WrightsGameTestsMeasure.online(site.player, false);
            }
        }
        site.check(job.finished(), "The job goes on: placed " + job.placed() + ", left " + job.left() + ", skipped " + job.skipped() + ", wait " + job.waitKind()
                + ", at " + job.cursor() + " of " + job.total() + ", queued " + job.queued() + ", paused " + job.paused() + ", instant " + JobManager.instant(site.player));
        return job;
    }

    private static int stones(Site site) {
        int stones = 0;
        for (BlockPos pos : BlockPos.betweenClosed(site.at.offset(-1, -3, -1), site.at.offset(5, 5, 5))) {
            stones += site.level.getBlockState(pos).is(Blocks.STONE) ? 1 : 0;
        }
        return stones;
    }

    private static void sphere(Site site, boolean pinned, boolean voids) {
        ShapeLaunch.place(site.player, new BlueprintPayloads.ShapePlace(site.at.offset(1, 0, 1), Direction.UP.get3DDataValue(), false, false, BlockPos.ZERO,
                Shapes.Kind.SPHERE.ordinal(), 3, 3, 3, 0, 0, Shapes.PIVOT_CENTER, false, voids, true, pinned, 0, 1, "minecraft:stone",
                com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, false, "", false, 1, false, false));
    }

    /** A floor that is only never dug is built on like any other. A shape through it leaves it, and counts what it left. */
    @GameTest(template = "test_empty")
    public static void youBuildOnAFloorThatIsNeverDug(GameTestHelper helper) {
        int[][] built = new int[2][3];
        int turn = 0;
        for (Block floor : List.of(Blocks.DIRT, Blocks.REINFORCED_DEEPSLATE)) {
            Site site = new Site(helper);
            Runnable lay = () -> {
                for (BlockPos pos : BlockPos.betweenClosed(site.at.offset(-1, -3, -1), site.at.offset(5, 5, 5))) {
                    boolean low = pos.getY() == site.at.getY() && pos.getX() >= site.at.getX() && pos.getX() < site.at.getX() + 3
                            && pos.getZ() >= site.at.getZ() && pos.getZ() < site.at.getZ() + 3;
                    site.level.setBlockAndUpdate(pos, (low ? floor : Blocks.AIR).defaultBlockState());
                }
            };
            lay.run();
            sphere(site, false, false);
            built[turn][0] = finish(site).left();
            built[turn][1] = stones(site);
            for (int x = 0; x < 3; x++) {
                site.check(site.is(x, floor), "The floor under the ball is gone: " + floor);
            }
            lay.run();
            sphere(site, true, true);
            BuildJob through = finish(site);
            built[turn][2] = stones(site);
            if (turn == 1) {
                site.check(site.is(0, floor) && site.is(1, floor) && site.is(2, floor), "The shape took the floor it goes through");
                site.check(through.left() > 0 && built[0][2] - built[1][2] == through.left(), "Left " + through.left() + ", but " + (built[0][2] - built[1][2]) + " are missing");
            }
            lay.run();
            ShapeLaunch.placeCells(site.player, new BlueprintPayloads.PlaceCells(List.of(site.at.east(2), site.at.east(3), site.at.east(4)), false, true, 0, 1,
                    "minecraft:stone", com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, "Bridge", 1, false, true));
            site.work();
            site.check(site.is(2, floor) && site.is(3, Blocks.STONE) && site.is(4, Blocks.STONE), "No bridge out from " + floor);
            turn++;
        }
        helper.assertTrue(built[0][0] == built[1][0] && built[0][1] == built[1][1] && built[0][1] > 7,
                "A ball on dirt has " + built[0][1] + " blocks, on the other floor " + built[1][1]);
        helper.assertTrue(KeptBlocks.onlyNeverDug(Blocks.REINFORCED_DEEPSLATE.defaultBlockState()) && KeptBlocks.onlyNeverDug(Blocks.BUDDING_AMETHYST.defaultBlockState()),
                "A block that stores nothing stops what builds");
        for (Block block : List.of(Blocks.CHEST, Blocks.SPAWNER, Blocks.SUSPICIOUS_SAND, Blocks.STONE, Blocks.OAK_SIGN)) {
            helper.assertFalse(KeptBlocks.onlyNeverDug(block.defaultBlockState()), block + " counts as one that is only never dug");
        }
        helper.succeed();
    }

    /** Copy, blueprints, Mirror, Swap and shapes all ask these, and a blueprint from before is stopped where it is placed. */
    @GameTest(template = "test_empty")
    public static void specialBlocksAreNeverCopiedOrPlaced(GameTestHelper helper) {
        Site site = new Site(helper);
        for (Block block : List.of(Blocks.BUDDING_AMETHYST, Blocks.REINFORCED_DEEPSLATE, Blocks.SPAWNER, Blocks.TRIAL_SPAWNER, Blocks.VAULT, Blocks.SUSPICIOUS_SAND, Blocks.FROGSPAWN)) {
            BlockState state = block.defaultBlockState();
            site.check(state.is(KeptBlocks.NEVER_DIG), block + " is not in the tag");
            site.check(!BlockFilters.canCopy(site.level, site.at, state, true, true), block + " can be copied");
            site.check(!BlockFilters.canStore(state) && !BlockFilters.canEdit(state) && !BlockFilters.canShapeMaterial(state), block + " can be picked");
            site.check(!BlockFilters.canExchange(site.level, site.at, state), block + " can be swapped");
            BuildJob job = site.build(0, state, null, true, true);
            site.check(site.is(0, Blocks.AIR) && job.skipped() == 1 && !job.hasRefunds(), block + " was placed");
        }
        for (Block block : List.of(Blocks.STONE, Blocks.GLASS, Blocks.ICE, Blocks.CHEST)) {
            site.check(BlockFilters.canCopy(site.level, site.at, block.defaultBlockState(), false, true), block + " can no longer be copied");
        }
        helper.succeed();
    }

    private static BuildJob reload(Site site, CompoundTag saved) {
        return BuildJob.load(saved, site.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BLOCK), site.level.registryAccess());
    }

    private static CompoundTag filledChest(Site site) {
        site.chest(0);
        CompoundTag nbt = site.level.getBlockEntity(site.at).saveWithoutMetadata(site.level.registryAccess());
        site.container(0).clearContent();
        site.set(0, Blocks.AIR);
        return nbt;
    }

    @GameTest(template = "test_empty")
    public static void undoTakesACopiedChestThatIsAsItWas(GameTestHelper helper) {
        Site site = new Site(helper);
        BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), filledChest(site), true, true);
        site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The copy has no diamonds");
        // The game was closed in between.
        job = reload(site, job.save(site.level.registryAccess()));
        site.undo(job, 0);
        site.check(site.is(0, Blocks.AIR) && job.left() == 0, "The untouched copy stayed");
        site.check(site.level.getEntitiesOfClass(ItemEntity.class, new AABB(site.at).inflate(3)).isEmpty(), "Its diamonds fell out");
        helper.succeed();
    }

    @GameTest(template = "test_empty")
    public static void undoLeavesAChestSomeoneUsed(GameTestHelper helper) {
        Site site = new Site(helper);
        CompoundTag nbt = filledChest(site);
        for (int change = 0; change < 3; change++) {
            BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), change == 2 ? null : nbt, true, true);
            Container chest = site.container(0);
            if (change == 0) {
                chest.setItem(4, chest.removeItemNoUpdate(3));
            } else if (change == 1) {
                chest.clearContent();
            } else {
                chest.setItem(0, new ItemStack(Items.DIRT));
            }
            site.undo(job, 0);
            site.check(site.is(0, Blocks.CHEST) && job.left() == 1 && job.skipped() == 1, "Change " + change + " was undone");
            chest.clearContent();
            site.set(0, Blocks.AIR);
        }
        BuildJob stone = site.build(0, STONE, null, true, true);
        site.undo(stone, 0);
        site.check(site.is(0, Blocks.AIR), "Stone was not undone");
        helper.succeed();
    }

    /** Undo data from before knows nothing about what was in the block. */
    @GameTest(template = "test_empty")
    public static void anOldUndoLeavesWhatHoldsSomething(GameTestHelper helper) {
        Site site = new Site(helper);
        CompoundTag nbt = filledChest(site);
        for (boolean full : new boolean[] {true, false}) {
            BuildJob job = site.build(0, Blocks.CHEST.defaultBlockState(), full ? nbt : null, true, true);
            CompoundTag saved = job.save(site.level.registryAccess());
            Nbt.getList(saved, "refunds", CompoundTag.TAG_COMPOUND).forEach(tag -> ((CompoundTag) tag).remove("data"));
            job = reload(site, saved);
            site.undo(job, 0);
            site.check(site.is(0, full ? Blocks.CHEST : Blocks.AIR), full ? "The full chest is gone" : "The empty chest stayed");
            if (full) {
                site.check(site.container(0).countItem(Items.DIAMOND) == 5, "The chest was emptied");
                site.container(0).clearContent();
                site.set(0, Blocks.AIR);
            }
        }
        helper.succeed();
    }

    /** A named banner falls with the sand under it and would lose its name, so the mirrored side is left alone. */
    @GameTest(template = "test_empty")
    public static void mirrorMiningLeavesANamedBannerOnSand(GameTestHelper helper) {
        Site site = new Site(helper);
        Entities.put(site.player, site.at.getX() + 2.5, site.at.getY(), site.at.getZ() + 1.5);
        for (int x : new int[] {0, 1, 3, 4}) {
            site.set(x, Blocks.STONE);
        }
        set(site, 4, 1, Blocks.SAND.defaultBlockState());
        set(site, 4, 2, Blocks.RED_BANNER.defaultBlockState());
        ItemStack banner = new ItemStack(Items.RED_BANNER);
        banner.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Ours"));
        ((net.minecraft.world.level.block.entity.BannerBlockEntity) site.level.getBlockEntity(site.at.offset(4, 2, 0))).applyComponentsFromItemStack(banner);
        for (int x : new int[] {0, 1}) {
            MirrorLaunch.mine(site.player, new BlueprintPayloads.MirrorMine(site.at.east(x), Block.getId(STONE), site.at.east(2),
                    Direction.EAST.get3DDataValue(), 0, 1, false, true, false));
            for (BuildJob job : new ArrayList<>(SchematicLibrary.get(site.level.getServer()).jobsFor(site.player.getUUID()))) {
                if (!job.finished()) {
                    site.work();
                }
            }
        }
        helper.runAfterDelay(40, () -> {
            String now = "3: " + site.level.getBlockState(site.at.east(3)) + ", 4: " + site.level.getBlockState(site.at.east(4)) + ", sand: "
                    + site.level.getBlockState(site.at.offset(4, 1, 0)) + ", banner: " + site.level.getBlockState(site.at.offset(4, 2, 0)) + ", at " + site.at;
            site.check(site.is(4, Blocks.STONE), "The stone under the banner was taken. " + now);
            site.check(site.level.getBlockEntity(site.at.offset(4, 2, 0)) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity there
                    && there.getCustomName() != null, "The banner or its name is gone. " + now);
            site.check(site.is(3, Blocks.AIR), "Nothing was mirrored. " + now);
            helper.succeed();
        });
    }

    /** Holding Shift opens the menu over every ordinary block, also one that is never dug. It stays away only from those that store something. */
    @GameTest(template = "test_empty")
    public static void theShiftMenuStaysAwayOnlyFromBlocksThatStore(GameTestHelper helper) {
        for (Block block : List.of(Blocks.SMOOTH_STONE, Blocks.SMOOTH_STONE_SLAB, Blocks.STONE_PRESSURE_PLATE, Blocks.OAK_LOG, Blocks.OAK_WALL_SIGN,
                Blocks.REINFORCED_DEEPSLATE, Blocks.BUDDING_AMETHYST, Blocks.RED_BED, Blocks.BELL)) {
            helper.assertFalse(KeptBlocks.mayHoldThings(block.defaultBlockState()), "No menu over " + block);
        }
        List<Block> away = new ArrayList<>(List.of(Blocks.CHEST, Blocks.ENDER_CHEST, Blocks.BARREL, Blocks.SHULKER_BOX, Blocks.FURNACE, Blocks.LECTERN, Blocks.SPAWNER,
                ModBlocks.WRIGHTPORT.get(), ModBlocks.RESEARCH_LAB.get()));
        away.addAll(others());
        for (Block block : away) {
            helper.assertTrue(KeptBlocks.mayHoldThings(block.defaultBlockState()), "The menu covers " + block);
        }
        helper.succeed();
    }

    /** Chests and machines from the mods that are there in this setup. */
    private static List<Block> others() {
        List<Block> found = new ArrayList<>();
        for (String id : List.of("ae2:sky_stone_chest", "ae2:drive", "mekanism:basic_bin", "mekanism:energized_smelter", "refinedstorage:disk_drive")) {
            net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(id)).ifPresent(found::add);
        }
        return found;
    }

    /** Both halves of a bed and a bell are not dug, though nothing is in them. */
    private static void bedAndBell(Site site) {
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.FACING, Direction.EAST);
        site.level.setBlock(site.at.east(8), bed, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        site.level.setBlock(site.at.east(9), bed.setValue(net.minecraft.world.level.block.BedBlock.PART, net.minecraft.world.level.block.state.properties.BedPart.HEAD),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        site.set(10, Blocks.BELL);
    }

    /** Build, Swap, Dig and Void through the same row as a player starts them, and then Undo: what stays, stays through all of it. */
    @GameTest(template = "test_empty")
    public static void noJobTakesThemAndNeitherDoesUndo(GameTestHelper helper) {
        List<Block> mods = others();
        int last = 10 + mods.size();
        for (String kind : List.of("build", "swap", "dig", "void")) {
            // Higher up than the tests beside this one, whose chests and rows would else stand in the same places.
            Site site = new Site(helper, new BlockPos(0, 350, 0));
            site.row();
            bedAndBell(site);
            for (int i = 0; i < mods.size(); i++) {
                site.set(11 + i, mods.get(i));
            }
            List<BlockPos> cells = new ArrayList<>();
            for (int x = 0; x <= last; x++) {
                cells.add(site.at.east(x));
            }
            switch (kind) {
                case "build" -> ShapeLaunch.placeCells(site.player, new BlueprintPayloads.PlaceCells(cells, true, true, 0, 1, "minecraft:gold_block",
                        com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, "Bridge", 1, false, false));
                case "swap" -> ShapeLaunch.place(site.player, new BlueprintPayloads.ShapePlace(site.at.east(last / 2), Direction.UP.get3DDataValue(), false, false, BlockPos.ZERO,
                        Shapes.Kind.BOX.ordinal(), last + 2, 1, 1, 0, 0, Shapes.PIVOT_CENTER, false, true, true, true, 0, 1, "minecraft:gold_block",
                        com.wrights.blueprint.ShapeSupply.CHEST_FIRST_ORDER, true, "", false, 1, false, false));
                default -> MineLaunch.mine(site.player, new BlueprintPayloads.MineArea(site.at, site.at.east(last), BlueprintPayloads.MineArea.QUARRY,
                        kind.equals("void") ? com.wrights.dig.DigMode.VOID : com.wrights.dig.DigMode.KEEP, 0, false));
            }
            BuildJob job = kind.equals("swap") ? finish(site) : site.work();
            Runnable stand = () -> {
                site.rowStands();
                site.check(site.is(8, Blocks.RED_BED) && site.is(9, Blocks.RED_BED) && site.is(10, Blocks.BELL), "The bed or the bell is gone: " + kind);
                for (int i = 0; i < mods.size(); i++) {
                    site.check(site.is(11 + i, mods.get(i)), mods.get(i) + " is gone: " + kind);
                }
            };
            stand.run();
            Block now = kind.equals("build") || kind.equals("swap") ? Blocks.GOLD_BLOCK : Blocks.AIR;
            site.check(site.is(0, now) && site.is(7, now), "The stone was not worked on: " + kind);
            if (now == Blocks.GOLD_BLOCK) {
                site.check(job.beginUndo(), "Nothing to undo: " + kind);
                CellPlacement.undoAll(site.level, site.level.getServer(), SchematicLibrary.get(site.level.getServer()), site.player, job);
                stand.run();
                site.check(!site.is(0, now) && !site.is(7, now), "Undo left the gold: " + kind);
            }
            // The next kind of job starts on the same place.
            for (BlockPos cell : cells) {
                KeptBlocks.forget(site.level, cell);
                site.level.setBlock(cell, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
        helper.succeed();
    }

    /** The controller asks this about the block under the crosshair: tools that work where you aim rest over these. */
    @GameTest(template = "test_empty")
    public static void toolsRestOverWhatDiggingLeaves(GameTestHelper helper) {
        List<Block> rest = new ArrayList<>(List.of(Blocks.CHEST, Blocks.FURNACE, Blocks.SPAWNER, Blocks.BUDDING_AMETHYST, ModBlocks.WRIGHTPORT.get(),
                ModBlocks.RESEARCH_LAB.get(), ModBlocks.BASIC_RESEARCH_LAB.get()));
        // A chest from another mod, in the setup that has one.
        net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse("ae2:sky_stone_chest")).ifPresent(rest::add);
        for (Block block : rest) {
            helper.assertTrue(KeptBlocks.fromDigging(block.defaultBlockState()), block + " is dug where you aim");
        }
        for (Block block : List.of(Blocks.STONE, Blocks.OAK_SIGN, Blocks.OAK_WALL_SIGN, Blocks.OAK_HANGING_SIGN, Blocks.CRAFTING_TABLE)) {
            helper.assertFalse(KeptBlocks.fromDigging(block.defaultBlockState()), block + " stops the tools");
        }
        // Digging leaves what crystals grow on, and Harvest still works there. It rests over all the others.
        List<Block> crystals = new ArrayList<>(List.of(Blocks.BUDDING_AMETHYST, Blocks.AMETHYST_CLUSTER));
        for (String id : List.of("ae2:flawless_budding_quartz", "ae2:damaged_budding_quartz", "ae2:quartz_cluster")) {
            net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.ResourceLocation.parse(id)).ifPresent(crystals::add);
        }
        for (Block block : crystals) {
            helper.assertTrue(HarvestJobs.target(block.defaultBlockState()), block + " stops Harvest");
        }
        for (Block block : List.of(Blocks.CHEST, Blocks.SPAWNER, Blocks.REINFORCED_DEEPSLATE, ModBlocks.WRIGHTPORT.get())) {
            helper.assertFalse(HarvestJobs.target(block.defaultBlockState()), block + " does not stop Harvest");
        }
        helper.succeed();
    }
}
